package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.util.NoSuchElementException
import java.util.concurrent.CountDownLatch
import scala.collection.immutable.ArraySeq

/** A scene that changes while frames are recorded, in flight and given up. */
class SceneFramesSuite extends SceneSuite {
  private val zero = Pga3dPoint(0, 0, 0)

  private def lamp(name: String): Model = Model(TestShapes.wall(1), glowing(name))

  /** how bright it is at (x, 0, 10) */
  private def glowAt(seen: HdrTestPixels, viewpoint: Viewpoint, x: Double): Double = {
    val at = TestCameras.pictured(viewpoint.groups(0).cameras(0), Pga3dPoint(x, 0, 10))
    Math.round(seen.nits((at.x * seen.width).toInt, (at.y * seen.height).toInt).r / glow * 100) / 100.0
  }

  deviceTest("removed, moved, changed and closed while frames are in flight: each frame shows what there was at its select") {
    withScene(dark, new OneVersion(0)) { scene =>
      withScope { scope =>
        val viewpoint = looking(zero, 256, 64)
        val models = ArraySeq.tabulate(4)(i => scene.load(lamp(s"lamp $i")))
        val nodes = models.zipWithIndex.map((model, i) => scene.add(model, at(1.5 * i - 3, 0, 10)))
        val pictures = ArraySeq.fill(6)(scope(new HdrPicture("test", 256, 64)))
        device.queue.flush().await()
        scope(new VulkanTestGate).holding {
          def frame(i: Int): Unit = device.queue.run(s"test/frame $i")(draw(_, scene, viewpoint, pictures(i)))

          frame(0)
          scene.remove(nodes(0))
          frame(1)
          scene.move(nodes(1), at(-3, 0, 10))
          frame(2)
          scene.change(models(2).material("lamp 2"), glowing("half", color = LinearColor(0.5, 0.5, 0.5)))
          frame(3)
          models(3).close()
          models(1).close()
          frame(4)
          scene.add(scene.load(lamp("new")), at(1.5, 0, 10))
          frame(5)
        }
        val seen = pictures.map(picture => ArraySeq(-3.0, -1.5, 0.0, 1.5).map(glowAt(HdrTestPixels.of(picture), viewpoint, _)))
        assert(seen(0) == ArraySeq(1, 1, 1, 1))
        assert(seen(1) == ArraySeq(0, 1, 1, 1))
        assert(seen(2) == ArraySeq(1, 0, 1, 1))
        assert(seen(3) == ArraySeq(1, 0, 0.5, 1))
        assert(seen(4) == ArraySeq(0, 0, 0.5, 0))
        assert(seen(5) == ArraySeq(0, 0, 0.5, 1))
      }
    }
  }

  deviceTest("the writer goes on while another thread records the passes of a frame, and a loader makes the buffers longer") {
    withScene(dark, new OneVersion(0)) { scene =>
      withPicture(looking(zero, 256, 64)) { picture =>
        val viewpoint = looking(zero, 256, 64)
        val node = scene.add(scene.load(lamp("lamp")), at(0, 0, 10))
        val (isSelected, isChanged) = (new CountDownLatch(1), new CountDownLatch(1))
        @volatile var list: VulkanCommandList | Null = null
        val recorder = new VulkanTestThread("recorder")({
          val made = device.queue.begin("test/frame")
          list = made
          val seen = try scene.select(made, viewpoint) finally isSelected.countDown()
          isChanged.await()
          scene.opaque(made, scene.prepass(made, seen, picture))
          picture.resolve(made)
          made.end()
        })
        isSelected.await()
        scene.move(node, at(3, 0, 10))
        for (i <- 0 until 40) scene.add(scene.load(lamp(s"more $i")), at(1.5, 0, 10))
        val later = device.queue.begin("test/later")
        scene.select(later, viewpoint)
        later.end()
        isChanged.countDown()
        recorder.join()
        device.queue.submit(list.nn, later)
        assert(ArraySeq(0.0, 1.5, 3.0).map(glowAt(HdrTestPixels.of(picture), viewpoint, _)) == ArraySeq(1, 0, 0))
        assert(ArraySeq(0.0, 1.5, 3.0).map(glowAt(drawn(scene, viewpoint), viewpoint, _)) == ArraySeq(0, 1, 1))
      }
    }
  }

  deviceTest("what a frame that is given up has taken comes with the next one") {
    withScene(dark, new OneVersion(0)) { scene =>
      val viewpoint = looking(zero, 256, 64)
      withPicture(viewpoint) { picture =>
        val model = scene.load(lamp("lamp"))
        val node = scene.add(model, at(-3, 0, 10))
        assert(intercept[IllegalStateException](device.queue.run("test/broken") { list =>
          draw(list, scene, viewpoint, picture)
          throw new IllegalStateException("broken")
        }).getMessage == "broken")
        assert(glowAt(drawn(scene, viewpoint), viewpoint, -3) == 1)
        scene.move(node, at(3, 0, 10))
        scene.change(model.material("lamp"), glowing("lamp", color = LinearColor(0.5, 0.5, 0.5)))
        device.queue.record("test/unwanted")(draw(_, scene, viewpoint, picture)).close()
        val seen = drawn(scene, viewpoint)
        assert(glowAt(seen, viewpoint, -3) == 0 && glowAt(seen, viewpoint, 3) == 0.5)
      }
    }
  }

  deviceTest("a model under a node goes where that goes, is hidden and removed with it, and leaves alone with its own model") {
    withScene(dark, new OneVersion(0)) { scene =>
      val viewpoint = looking(zero, 256, 64)
      val (car, spot) = (scene.load(lamp("car")), scene.load(lamp("spot")))
      val place = scene.add(at(-3, 0, 10), name = "place")

      def lit: ArraySeq[Double] = {
        val seen = drawn(scene, viewpoint)
        ArraySeq(-3.0, -1.5, 0.0, 1.5, 3.0).filter(glowAt(seen, viewpoint, _) == 1)
      }

      assert(lit.isEmpty)
      val placeholder = scene.add(spot, at(1.5, 0, 0), under = place)
      assert(lit == ArraySeq(-1.5))
      scene.remove(placeholder)
      val body = scene.add(car, Placement.id, under = place)
      val lampOnCar = scene.add(spot, at(1.5, 0, 0), under = body)
      val eye = scene.add(at(0, 1, 0), "eye", under = body)
      assert(lit == ArraySeq(-3.0, -1.5) && lampOnCar.toString == "place/wall/wall" && place.node("eye") == eye)
      val roots = scene.tables.objects.extras
      assert(records(roots, body.parts.head.firstSlot, 1).head.group == records(roots, lampOnCar.parts.head.firstSlot, 1).head.group)

      scene.move(place, at(0, 0, 10))
      assert(lit == ArraySeq(0.0, 1.5) && eye.inWorld().pose.origin == Pga3dPoint(0, 1, 10))
      scene.move(lampOnCar, at(3, 0, 0))
      assert(lit == ArraySeq(0.0, 3.0))
      scene.show(place, isShown = false)
      assert(lit.isEmpty)
      scene.show(place)
      spot.close()
      assert(lit == ArraySeq(0.0) && body.children == ArraySeq(eye) && scene.roots == ArraySeq(place))
      scene.remove(place)
      assert(lit.isEmpty && scene.roots.isEmpty && scene.tables.objects.slots.taken == 0)
      assert(intercept[IllegalStateException](scene.move(eye, Pga3dMotor.id)).getMessage ==
        "place/wall/eye is not in the scene any more: it is removed, or its model is closed")
    }
  }

  deviceTest("trees of one forest carry what is put under it, each its own") {
    withScene(dark, new OneVersion(0)) { scene =>
      val viewpoint = looking(zero, 256, 64)
      val forest = scene.add(scene.load(lamp("tree")), FlatArray.from(ArraySeq(at(-3, 0, 10), at(0, 0, 10))))
      scene.add(scene.load(lamp("nest")), at(1.5, 0, 0), under = forest)
      scene.move(forest, 1, at(1.5, 0, 10))
      val seen = drawn(scene, viewpoint)
      assert(ArraySeq(-3.0, -1.5, 0.0, 1.5, 3.0).map(glowAt(seen, viewpoint, _)) == ArraySeq(1, 1, 0, 1, 1))
    }
  }

  deviceTest("a scene does not change the parameters of a material of another one") {
    withScene(dark, new OneVersion(0), TestTypes.tinted) { scene =>
      withScene(dark, new OneVersion(0), TestTypes.tinted) { other =>
        val material = Material("tint", slot = TestTypes.tintedSlot(1, 0, 0.5, TestShapes.plain("map", 1, 2, 3)))
        val entry = other.load(Model(TestShapes.wall(1), material)).parameters("tint", TestTypes.tinted)
        assert(intercept[IllegalArgumentException](scene.change(entry, entry.value.copy(red = 7))).getMessage == "the parameters of the material 'tint' are loaded by another scene")
        assert(entry.value.red == 1)
        other.change(entry, entry.value.copy(red = 7))
        assert(entry.value.red == 7)
      }
    }
  }

  deviceTest("a mistake is refused by name with what to do, and the scene goes on") {
    withScene(dark, new OneVersion(0), TestTypes.tinted) { scene =>
      val model = scene.load(lamp("lamp"))
      val node = scene.add(model, at(0, 0, 10))
      val viewpoint = looking(zero, 256, 64)

      def refusal(body: => Unit): String = intercept[RuntimeException](body).getMessage.nn

      val gone = scene.add(model, at(3, 0, 10))
      scene.remove(gone)
      scene.remove(gone)
      val isGone = "wall is not in the scene any more: it is removed, or its model is closed"
      assert(refusal(scene.move(gone, Pga3dMotor.id)) == isGone && refusal(scene.show(gone)) == isGone && refusal(scene.fixVersion(gone, 1)) == isGone)
      assert(refusal(scene.add(model, at(0, 0, 0), under = gone)) == isGone)
      val nowhere = Pga3dTranslator.addVector(Pga3dVector(Double.NaN, 0, 0)).toMotor
      assert(refusal(scene.move(node, nowhere)).endsWith(": a place is finite, within 2^31 m of zero") && refusal(scene.add(model, nowhere)).startsWith("wall is to stand at"))
      assert(refusal(scene.move(node, at(3e9, 0, 0))).contains("3.0E9"))
      assert(refusal(scene.emit(node, -1)) == "wall is to emit -1.0 times what its materials do")
      assert(refusal(scene.fixVersion(node, -2)) == "wall is to show the version -2: the finest is 0")
      assert(intercept[NoSuchElementException](node.node("door")).getMessage == "no node is called 'door', there are wall")

      withScene(dark, new OneVersion(0)) { other =>
        val stranger = other.load(lamp("stranger"))
        assert(refusal(scene.add(stranger, at(0, 0, 0))) == "the model 'wall' is loaded by another scene: `load` it by this one too")
        assert(refusal(scene.move(other.add(stranger, at(0, 0, 0)), Pga3dMotor.id)) == "wall stands in another scene")
        assert(refusal(scene.emit(node, 1, stranger.material("stranger"))) == "nothing at wall and below it has the material 'stranger'")
        assert(refusal(scene.change(stranger.material("stranger"), glowing("stranger"))) == "material 'stranger' is loaded by another scene")
      }

      val unknown = scene.load(Model(TestShapes.wall(1), Material("road", slot = MaterialSlot("wet_road", Map.empty, Map.empty))))
      assert(unknown.notes == ArraySeq("material 'road' is for the type 'wet_road', which the scene was not given: it is drawn as 'standard'") && model.notes.isEmpty)

      withScope { scope =>
        val single = scope(new HdrPicture("single", 256, 64, samples = 1))
        assert(refusal(device.queue.run("test/single")(draw(_, scene, viewpoint, single))) == "the scene is not prepared for a picture of " +
          s"${HdrPicture.formats(samples = 1)}: call `Scene.prepare` before the first frame that draws into it")
        val picture = scope(new HdrPicture("test", 256, 64))
        var old: SceneDraws | Null = null
        device.queue.run("test/first")(list => old = scene.prepass(list, scene.select(list, viewpoint), picture))
        assert(refusal(device.queue.run("test/second")(scene.opaque(_, old.nn))) ==
          "the list \"test/second\" draws what another list has culled, or one that is submitted or given up")
      }

      model.close()
      assert(refusal(scene.move(node, Pga3dMotor.id)) == isGone && refusal(scene.add(model, at(0, 0, 10))) == "the model 'wall' is closed")
      assert(glowAt(drawn(scene, viewpoint), viewpoint, 0) == 0)
    }
  }

  deviceTest("a second thread that changes the scene is told so, one that loads and prepares is not") {
    withScene(dark, new OneVersion(0)) { scene =>
      val model = scene.load(lamp("lamp"))
      val (isInside, mayGo) = (new CountDownLatch(1), new CountDownLatch(1))
      val writer = new VulkanTestThread("physics")(scene.tables.writer("move") {
        isInside.countDown()
        mayGo.await()
      })
      isInside.await()
      val told = "calls `add` while \"physics\" is in `move`: a scene is changed by one thread at a time, only `load` and `prepare` are for any"
      assert(intercept[IllegalStateException](scene.add(model, at(0, 0, 10))).getMessage.nn.endsWith(told))
      assert(intercept[IllegalStateException](model.close()).getMessage.nn.contains("calls `SceneModel.close` while"))
      scene.load(lamp("another"))
      scene.prepare(HdrPicture.formats(samples = 1))
      mayGo.countDown()
      writer.join()
      scene.add(model, at(0, 0, 10))
      assert(scene.roots.size == 1)
    }
  }

  deviceTest("types and kinds of pictures come in any order, on two threads, and all of them draw") {
    withScene(dark, new OneVersion(0), TestTypes.tinted, TestTypes.swinging) { scene =>
      val white = TestShapes.plain("white", 255, 255, 255)
      val loader = new VulkanTestThread("loader")(for (slot <- ArraySeq(TestTypes.tintedSlot(1, 1, 1, white), TestTypes.swingingSlot(0))) {
        scene.load(Model(TestShapes.wall(1), glowing("own").copy(slot = slot)))
      })
      for (samples <- ArraySeq(1, 4)) scene.prepare(HdrPicture.formats(samples))
      loader.join()
      for (samples <- ArraySeq(1, 4); name <- ArraySeq("tinted", "swinging")) {
        val pipelines = scene.pipelines.materials
        assert(pipelines.color(DrawBucket(name, MaterialCoverage.Opaque, doubleSided = false, wideIndices = false), HdrPicture.formats(samples)) != null)
      }
    }
  }

  deviceTest("a model closed after its scene is closed already, and a load that is refused leaves nothing") {
    withScope { scope =>
      val scene = scope(new Scene(glsl, dark, HdrPicture.formats(), new OneVersion(0), ArraySeq(MaterialType("broken",
        "Surface surface(SurfacePoint at, MaterialRow row, Swing own) { return no; }")((_, _) => Swing(0))), small))
      val model = scene.load(lamp("lamp"))
      val refused = intercept[IllegalArgumentException](scene.load(Model(TestShapes.wall(2), Material("bad", slot = MaterialSlot("broken", Map.empty, Map.empty)))))
      assert(refused.getMessage.nn.startsWith("material type 'broken': broken:1: "))
      for (_ <- 0 until 2) device.queue.run("test/empty")(_ => ()).await()
      device.queue.flush()
      assert(scene.tables.materials.numbers.taken == 1 && scene.tables.geometry.vertexNumbers.taken == 4)
      scene.close()
      model.close()
    }
  }
}

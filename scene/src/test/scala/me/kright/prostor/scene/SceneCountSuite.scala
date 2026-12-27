package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.pipeline.DrawKind
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

class SceneCountSuite extends SceneSuite {
  private val zero = Pga3dPoint(0, 0, 0)

  private def counted(scene: Scene, viewpoint: Viewpoint, samples: Int = 4)(using VulkanDevice): SceneCounts = withPicture(viewpoint, samples) { picture =>
    scene.prepare(picture.colorOverDepth.targets)
    Using.resource(scene.count(viewpoint, picture))(_.await())
  }

  private def fill(scene: Scene, random: Random): ArraySeq[SceneNode] = {
    val glass = scene.tables.load(Model(TestParts.mesh(random, "glass", lods = 2), Material("glass", MaterialState.Blended)))
    val marking = scene.tables.load(Model(TestParts.mesh(random, "marking", lods = 2), Material("marking", MaterialState.Marking(1))))
    val models = TestScenes.models(random, scene.tables) :+ glass :+ marking
    models.foreach(model => scene.pipelines.prepare(model.materials.map(material => DrawKind.of(material.materialType, material.value))))
    models.map(model => scene.add(model, TestParts.placements(random, 600)))
  }

  private def frameOf(scene: Scene, viewpoint: Viewpoint, samples: Int)(using VulkanDevice): Culled = withPicture(viewpoint, samples) { picture =>
    withScope { scope =>
      var readback: CulledReadback | Null = null
      device.queue.run("test/frame") { list =>
        val seen = scene.select(list, viewpoint)
        readback = new CulledReadback(scope, list, seen, scene.prepass(list, seen, picture), CullView.ofDisplays(viewpoint))
      }
      readback.nn.await()
    }
  }

  displaysTest("counts of three displays are those of the draws of a frame, by one sample a pixel and by four") {
    withScene(daylight, new LodByError(pixels = 1.5, band = 0.25)) { scene =>
      val random = new Random(1)
      val roots = fill(scene, random)
      scene.show(roots(3), isShown = false)
      scene.seenIn(roots(5), ViewKind.Mirror)
      val viewpoint = TestScenes.cockpit(random, zero, displays = 3)
      for (samples <- ArraySeq(1, 4)) {
        val counts = counted(scene, viewpoint, samples)
        val frame = frameOf(scene, viewpoint, samples)
        assert(counts.objects == roots.size * 600 && counts.hidden == 600 && counts.displays.size == 3 && counts.strips.isEmpty && counts.mirrors.isEmpty)
        for ((view, list) <- counts.displays.zipWithIndex) {
          val rows = frame.rows.filter(_.list == list)
          val commands = rows.flatMap(_.shown(device.has(VulkanFeature.DrawIndirectCount)))
          val blended = scene.tables.objects.buckets.size
          val glasses = (1 to blended).filter(scene.tables.objects.buckets(_).coverage == MaterialCoverage.Blended)
          val glassObjects = rows.filter(row => glasses.contains(row.bucket)).flatMap(_.shown(hasCount = false)).map(_.instanceCount).sum
          assert(view.objects == (0 until counts.objects).count(frame.isSeen(list, _)) && view.objects > 20)
          assert(view.triangles == commands.map(command => command.indexCount.toLong / 3 * command.instanceCount).sum)
          assert(view.draws == rows.filterNot(row => glasses.contains(row.bucket)).map(_.length).sum + glassObjects)
          assert(view.switching == rows.filter(_.isSwitching).flatMap(_.shown(hasCount = false)).map(_.instanceCount).sum / 2)
          assert(view.triangles == view.meshes.map(_.triangles).sum && view.triangles == view.trianglesByVersion.sum)
          assert(view.objects + view.switching == view.meshes.map(_.objects).sum && view.objects == view.buckets.map(_.objects).sum)
          assert(view.notForKind == 600 && view.objects + view.beyond.map(_.objects).sum + 1200 == counts.objects)
          assert(view.meshes.map(_.triangles) == view.meshes.map(_.triangles).sortBy(-_))
        }
        assert((samples == 1) == counts.displays.forall(_.switching == 0))
      }
    }
  }

  deviceTest("what is not drawn is counted by the side it is beyond") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val ball = scene.load(Model(TestShapes.sphere(rings = 8), Material("ball")))
      val places = ArraySeq(ahead(10), ahead(10, x = 50), ahead(10, x = 50), ahead(10, x = -50), ahead(10, y = 50), ahead(10, y = -50), ahead(-10))
      scene.add(ball, FlatArray.from(places))
      val view = counted(scene, looking(zero, 200, 200)).displays(0)
      assert(view.beyond.map(_.toTuple).toMap == Map(ViewSide.Left -> 2, ViewSide.Right -> 1, ViewSide.Top -> 1, ViewSide.Bottom -> 1, ViewSide.Near -> 1))
      assert(view.toString.startsWith("display 1: 1 object drawn: 256 triangles, 1 draw\n  not drawn: 2 beyond the left side, 1 beyond the right side"), view)
    }
  }

  deviceTest("a mirror is counted by itself, under the name of its node") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val glass = Node("mirror", ahead(2), ArraySeq(MeshPart(TestShapes.wall(1), MirrorMaterial(Material("silver")))), ArraySeq.empty)
      scene.add(scene.load(new Model(Node("car", Placement.id, ArraySeq.empty, ArraySeq(glass)), ArraySeq.empty)), Placement.id)
      scene.add(scene.load(Model(TestShapes.sphere(rings = 8), Material("behind"))), ahead(-5))
      val counts = counted(scene, looking(zero, 200, 200))
      assert(counts.displays.map(_.objects) == Seq(1) && counts.mirrors.map(view => (view.name, view.objects)) == Seq(("the mirror car/mirror", 2)))
      scene.mirrors.isOn = false
      assert(counted(scene, looking(zero, 200, 200)).mirrors.isEmpty)
    }
  }

  deviceTest("a scene without things, or with hidden ones alone, is counted too") {
    withScene(daylight, new OneVersion(0)) { scene =>
      assert(counted(scene, looking(zero, 100, 100)) == SceneCounts(0, 0, ArraySeq(ViewCounts("display 1", ViewKind.Display, isShown = true, 0, 0,
        ViewSide.values.to(ArraySeq).map(side => (side = side, objects = 0)), 0, 0, 0, 0, 0, 0, 0, 0, ArraySeq.empty, ArraySeq.empty))))
      scene.show(scene.add(scene.load(Model(TestShapes.sphere(rings = 8), Material("ball"))), ahead(5)), isShown = false)
      val counts = counted(scene, looking(zero, 100, 100))
      assert(counts.objects == 1 && counts.hidden == 1 && counts.displays(0).objects == 0)
      assert(counts.toString == "1 object in the scene, 1 hidden\ndisplay 1: 0 objects drawn")
    }
  }

  deviceTest("`ready` never waits, and the counts are of the moment they were asked for") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val root = scene.add(scene.load(Model(TestShapes.sphere(rings = 8), Material("ball"))), ahead(5))
      val viewpoint = looking(zero, 100, 100)
      withPicture(viewpoint) { picture =>
        withScope { scope =>
          val gate = scope(new VulkanTestGate)
          val counting = gate.holding {
            val counting = scope(scene.count(viewpoint, picture))
            assert(counting.ready == null)
            scene.remove(root)
            counting
          }
          assert(counting.await().displays(0).objects == 1 && counting.ready == counting.await())
        }
      }
    }
  }

  deviceTest("a question inside the body of a frame is refused by name, and one after it is not") {
    withScene(daylight, new OneVersion(0)) { scene =>
      scene.add(scene.load(Model(TestShapes.sphere(rings = 8), Material("ball"))), ahead(5))
      val viewpoint = looking(zero, 100, 100)
      withPicture(viewpoint) { picture =>
        val refused = intercept[IllegalStateException](device.queue.run("test/frame") { list =>
          scene.select(list, viewpoint)
          scene.count(viewpoint, picture)
        })
        assert(refused.getMessage.nn.contains("\"scene/count\" counts on the list \"test/frame\", which is not submitted before it"), refused.getMessage)
        assert(counted(scene, viewpoint).displays(0).objects == 1)
      }
    }
  }

  /** everything moves, some of it for some frames only; what tracks and pictures tell of each frame */
  private def run(ask: (Scene, Viewpoint, HdrPicture, SceneNode, Int) => Unit)(using VulkanDevice): ArraySeq[(HdrTestPixels, String)] = {
    withScene(daylight, new LodByError(pixels = 1.5, band = 0.25)) { scene =>
      scene.framesToRest = 3
      val roots = fill(scene, new Random(2))
      val mirror = scene.add(scene.load(Model(TestShapes.wall(30), MirrorMaterial(Material("silver")))), ahead(60))
      val track = scene.trackCasters()
      val viewpoint = TestCameras.cockpit(Pga3dTranslator.addVector(Pga3dVector(0, 1, 0)).toMotor, width = 300, height = 200)
      withPicture(viewpoint) { picture =>
        ArraySeq.tabulate(12) { i =>
          if (i % 5 < 2) scene.move(roots(0), stand = i, Placement(Pga3dTranslator.addVector(Pga3dVector(i, 0, 20)).toMotor))
          if (i == 4) scene.remove(roots(1))
          if (i == 6) scene.show(roots(2), isShown = false)
          if (i == 7) scene.add(roots(0).parts(0).model, ahead(15))
          ask(scene, viewpoint, picture, roots(0), i)
          var told = ""
          device.queue.run("test/frame") { list =>
            val seen = scene.select(list, viewpoint)
            track.take(list)
            told = s"${track.everything} ${track.still.size} ${(0 until track.moving.size).map(k => (track.movingSlot(k), track.moving(k)))}"
            scene.mirrors.draw(list, seen, picture)()
            val draws = scene.prepass(list, seen, picture)
            scene.opaque(list, draws)
            scene.blended(list, draws)
            picture.resolve(list)
          }
          (HdrTestPixels.of(picture), told)
        }
      }
    }
  }

  displaysTest("frames with questions between them are those without, bit for bit, and so is what is told of shadows") {
    val alone = run((_, _, _, _, _) => ())
    val asked = run { (scene, viewpoint, picture, node, i) =>
      if (i % 2 == 0) Using.resource(scene.count(viewpoint, picture))(_.await())
      if (i % 3 == 0) scene.explain(looking(Pga3dPoint(i, 0, 0), 300, 200), picture, node, stand = i)
      if (i == 7) scene.count(viewpoint, picture).close()
    }
    for (i <- alone.indices) {
      requireEqual(alone(i)._1, asked(i)._1, s"frame $i")
      assert(alone(i)._2 == asked(i)._2, s"frame $i")
    }
    assert(alone.map(_._2).distinct.size > 4)
  }
}

class SceneCountWithoutCountSuite extends SceneCountSuite, WithoutDrawCount

package me.kright.prostor.scene

import me.kright.gametools.flatarray.{FlatArray, FlatView}
import me.kright.gametools.pga3d.geom.Pga3dSphere
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*
import me.kright.prostor.scene.gpu.ObjectBounds
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq
import scala.util.Using

class CasterTrackSuite extends SceneSuite {
  private val viewpoint = looking(Pga3dPoint(0, 0, 0), 64, 40)
  private val still = ViewKind.all & ~ViewKind.MovingShadow.bit
  private val moving = ViewKind.all & ~ViewKind.StillShadow.bit

  private final case class Told(everything: Boolean, still: Seq[Pga3dSphere], moving: Seq[(slot: Int, move: CasterMove)]) derives CanEqual {
    def ofMoving: Seq[CasterMove] = moving.map(_.move)
  }

  private val nothing = Told(everything = false, Seq.empty, Seq.empty)

  private def toldOf(track: CasterTrack): Told = {
    Told(track.everything, all(track.still), (0 until track.moving.size).map(i => (track.movingSlot(i), CasterMove(rounded(track.moving(i).before), rounded(track.moving(i).after)))))
  }

  private def all(view: FlatView[Pga3dSphere]): Seq[Pga3dSphere] = (0 until view.size).map(i => rounded(view(i)))

  /** to micrometres: the radius of a mesh is a little more than that of its shape */
  private def rounded(ball: Pga3dSphere): Pga3dSphere = {
    def whole(x: Double): Double = Math.rint(x * 1e6) / 1e6 + 0.0

    ballAt(whole(ball.center.x), whole(ball.center.y), whole(ball.center.z), whole(ball.r))
  }

  private def selected(list: VulkanCommandList, scene: Scene, track: CasterTrack): Told = {
    scene.select(list, viewpoint)
    track.take(list)
    toldOf(track)
  }

  private def frame(scene: Scene, track: CasterTrack)(using VulkanDevice): Told = {
    var told = nothing
    device.queue.run("test/frame")(list => told = selected(list, scene, track))
    told
  }

  private def ballAt(x: Double, y: Double = 0, z: Double = 0, r: Double = 1): Pga3dSphere = Pga3dSphere(Pga3dPoint(x, y, z), r)

  private def ball(name: String = "ball", state: MaterialState = MaterialState.Opaque, slot: MaterialSlot | Null = null): Model = {
    Model(TestShapes.sphere(rings = 8), Material(name, state, slot = slot))
  }

  private def kindsOf(scene: Scene, node: SceneNode, stand: Int = 0)(using VulkanDevice): Int = {
    ObjectBounds.seenIn.of(records(scene.tables.objects.bounds, node.parts.head.firstSlot + stand, 1).head.chain)
  }

  private def withTracked(types: MaterialType[?]*)(body: (Scene, CasterTrack, SceneModel) => Unit)(using VulkanDevice): Unit = {
    withScene(dark, new OneVersion(0), types*) { scene =>
      Using.resource(scene.trackCasters()) { track =>
        assert(frame(scene, track) == nothing.copy(everything = true) && frame(scene, track) == nothing)
        body(scene, track, scene.load(ball()))
      }
    }
  }

  deviceTest("what begins to move leaves what is still, and comes back when it has rested") {
    withTracked() { (scene, track, model) =>
      scene.framesToRest = 3
      val node = scene.add(model, at(5, 0, 0))
      assert(frame(scene, track) == nothing.copy(still = Seq(ballAt(5))) && kindsOf(scene, node) == still)
      val slot = node.parts.head.firstSlot

      scene.move(node, at(6, 0, 0))
      assert(frame(scene, track) == Told(false, Seq(ballAt(5)), Seq((slot, CasterMove(ballAt(5), ballAt(6))))) && kindsOf(scene, node) == moving)
      scene.move(node, at(8, 0, 0))
      assert(frame(scene, track) == nothing.copy(moving = Seq((slot, CasterMove(ballAt(6), ballAt(8))))))
      for (_ <- 1 to 2) assert(frame(scene, track) == nothing && kindsOf(scene, node) == moving)
      assert(frame(scene, track) == Told(false, Seq(ballAt(8)), Seq((slot, CasterMove(ballAt(8), ballAt(8))))) && kindsOf(scene, node) == still)
      assert(frame(scene, track) == nothing)
    }
  }

  deviceTest("a move to the same place is none, of a node, of a stand and of what is below") {
    withTracked() { (scene, track, model) =>
      val node = scene.add(model, at(5, 0, 0))
      val forest = scene.add(model, FlatArray.from(ArraySeq(at(20, 0, 0), at(30, 0, 0), at(40, 0, 0))))
      val below = scene.add(model, at(0, 3, 0), under = node)
      assert(frame(scene, track).still.toSet == Set(ballAt(5), ballAt(5, 3), ballAt(20), ballAt(30), ballAt(40)))
      scene.move(node, at(5, 0, 0))
      scene.move(node, at(5, 0, 0).pose)
      scene.move(forest, 1, at(30, 0, 0))
      scene.move(below, at(0, 3, 0))
      assert(frame(scene, track) == nothing)
      scene.move(forest, 1, at(30, 0, 1))
      assert(frame(scene, track).ofMoving == Seq(CasterMove(ballAt(30), ballAt(30, 0, 1))))
      assert((0 until 3).map(kindsOf(scene, forest, _)) == Seq(still, moving, still))
      scene.move(node, at(5, 1, 0))
      assert(frame(scene, track).ofMoving.toSet == Set(CasterMove(ballAt(5), ballAt(5, 1)), CasterMove(ballAt(5, 3), ballAt(5, 4))))
      scene.move(node, at(5, 1, 0, scale = 2))
      assert(frame(scene, track).ofMoving.toSet == Set(CasterMove(ballAt(5, 1), ballAt(5, 1, r = 2)), CasterMove(ballAt(5, 4), ballAt(5, 7, r = 2))))
    }
  }

  deviceTest("the heights of what casts are those of boxes, turned and scaled as they stand, without what has gone") {
    withTracked() { (scene, track, model) =>
      def span(): Double = {
        frame(scene, track)
        track.heights.look()
        track.heights.span
      }
      assert(track.heights.span == 0 && span() == 0)
      val lying = Pga3dRotor.rotation(from = Pga3dVector(0, 0, -1), to = Pga3dVector(0, 1, 0)).toMotor
      scene.add(scene.load(Model(TestShapes.wall(side = 2000), Material("field"))), Placement(lying))
      assert(span() < 1e-3, "a field 2 km wide")
      scene.add(model, FlatArray.from(ArraySeq(at(5, 3, 0), at(5, 30, 0, scale = 2))))
      assert(Math.abs(span() - 32) < 1e-2)
      val tower = scene.add(model, at(500, 700, 0))
      assert(Math.abs(span() - 701) < 1e-2)
      scene.show(tower, isShown = false)
      assert(Math.abs(span() - 32) < 1e-2, "a hidden tower")
      scene.show(tower)
      assert(Math.abs(span() - 701) < 1e-2, "the tower again")
      scene.remove(tower)
      assert(Math.abs(span() - 32) < 1e-2)
      scene.add(model, at(0, -20_000, 0, scale = 1e-5))
      assert(Math.abs(span() - 32) < 1e-2, "what is hidden far below")
    }
  }

  deviceTest("one who asks later takes nothing from the first; what swayed before anybody asked moves") {
    withScene(dark, new OneVersion(0), TestTypes.waving) { scene =>
      val swaying = scene.add(scene.load(ball("wave", slot = MaterialSlot("waving", Map("metres" -> 0.25), Map.empty))), at(9, 0, 0))
      val node = scene.add(scene.load(ball()), at(5, 0, 0))
      Using.resource(scene.trackCasters()) { track =>
        frame(scene, track)
        assert(kindsOf(scene, swaying) == moving && frame(scene, track).moving.map(_.slot) == Seq(swaying.parts.head.firstSlot))
        scene.move(node, at(6, 0, 0))
        Using.resource(scene.trackCasters()) { second =>
          assert(frame(scene, track).ofMoving.contains(CasterMove(ballAt(5), ballAt(6))))
          assert(frame(scene, second).everything)
        }
      }
    }
  }

  deviceTest("whatever changes a shadow in its place is told once") {
    withTracked() { (scene, track, _) =>
      val sphere = TestShapes.sphere(rings = 8)
      val model = scene.load(Model(MeshShapes.withLods(sphere, MeshLod(0, sphere.indices.size, 0), MeshLod(0, sphere.indices.size / 2, 0.5)), Material("ball")))
      val cut = scene.load(ball("cut", MaterialState.CutOut(0.5)))
      val nodes = ArraySeq(scene.add(model, at(5, 0, 0)), scene.add(cut, at(9, 0, 0)))
      frame(scene, track)
      val (here, there) = (nothing.copy(still = Seq(ballAt(5))), nothing.copy(still = Seq(ballAt(9))))

      def told(change: => Unit): Told = {
        change
        val told = frame(scene, track)
        assert(frame(scene, track) == nothing)
        told
      }

      assert(told(scene.show(nodes(0), isShown = false)) == here && told(scene.show(nodes(0))) == here)
      assert(told(scene.seenIn(nodes(0), ViewKind.Display)) == here && told(scene.seenIn(nodes(0), ViewKind.Shadow)) == here)
      assert(told(scene.seenIn(nodes(0), ViewKind.values*)) == here || kindsOf(scene, nodes(0)) == still)
      assert(told(scene.fixVersion(nodes(0), 1)) == here && told(scene.fixVersion(nodes(0), 1)) == nothing)

      val material = cut.materials.find(_.value.name == "cut").get
      val value = material.value
      assert(told(scene.change(material, value.copy(state = MaterialState.CutOut(0.25)))) == there)
      assert(told(scene.change(material, material.value.copy(opacity = 0.75))) == there)
      assert(told(scene.change(material, material.value.copy(uv = UvTransform(scale = Uv(2, 2))))) == there)
      assert(told(scene.change(material, material.value.copy(baseColorMap = TestShapes.plain("holes", 1, 2, 3)))) == there)
      assert(told(scene.change(material, material.value.copy(doubleSided = true))) == there)
      assert(told(scene.change(material, material.value.copy(roughness = 0.1, emission = LinearColor(1, 2, 3)))) == nothing)
      assert(told(scene.change(material, material.value.copy(state = MaterialState.Blended))) == there)
      assert(told(scene.change(material, material.value.copy(opacity = 0.5))) == nothing && told(scene.show(nodes(1), isShown = false)) == nothing)
      scene.show(nodes(1))
      assert(told(scene.change(material, value)) == there)
      assert(told(scene.change(material, value.copy(state = MaterialState.Marking()))) == there && told(scene.change(material, value)) == there)
      assert(told(scene.emit(nodes(0), 3)) == nothing)

      assert(told(scene.remove(nodes(0))) == here && told(cut.close()) == there)
    }
  }

  deviceTest("a slot that goes to another thing in one frame tells of both, whatever moved there") {
    withTracked() { (scene, track, model) =>
      val first = scene.add(model, at(5, 0, 0))
      frame(scene, track)
      scene.move(first, at(6, 0, 0))
      frame(scene, track)
      val slot = first.parts.head.firstSlot
      scene.move(first, at(7, 0, 0))
      scene.remove(first)
      val second = scene.add(model, at(50, 0, 0))
      assert(second.parts.head.firstSlot == slot)
      val told = frame(scene, track)
      assert(told.still == Seq(ballAt(50)) && told.ofMoving.exists(_.before == ballAt(6)) && kindsOf(scene, second) == still)
      assert(frame(scene, track) == nothing)
      scene.remove(second)
      scene.add(model, at(60, 0, 0))
      assert(frame(scene, track).still == Seq(ballAt(50), ballAt(60)))
    }
  }

  deviceTest("what never cast is not told, nor what moves unseen by shadows") {
    withTracked() { (scene, track, _) =>
      val unseen = Seq(MaterialState.Blended, MaterialState.Marking()).map(state => scene.add(scene.load(ball(s"$state", state)), at(5, 0, 0)))
      val node = scene.add(scene.load(ball()), at(9, 0, 0))
      scene.seenIn(node, ViewKind.Display, ViewKind.Mirror)
      assert(frame(scene, track) == nothing)
      unseen.foreach(scene.move(_, at(6, 0, 0)))
      scene.move(node, at(10, 0, 0))
      assert(frame(scene, track) == nothing)
      unseen.foreach(scene.remove)
      assert(frame(scene, track) == nothing)
    }
  }

  deviceTest("a live mesh moves while its vertices do, and its ball is that of the vertices") {
    withTracked() { (scene, track, _) =>
      scene.framesToRest = 2
      Using.resource(scene.live(TestFlag.mesh, Material("cloth"), at(0, 0, 9).pose)) { flag =>
        val flat = frame(scene, track).still.head
        TestFlag.wave(flag, height = 0.5, phase = 1)
        scene.update(flag)
        val told = frame(scene, track)
        val waved = flag.node.parts.head.mesh.sphere
        assert(told.still == Seq(flat) && told.ofMoving.map(_.before) == Seq(flat) && waved.r > flat.r)
        assert(told.moving.head.move.after == rounded(Pga3dSphere(waved.center + Pga3dVector(0, 0, 9), waved.r)))
        assert(frame(scene, track) == nothing)
        assert(frame(scene, track).still == Seq(told.moving.head.move.after))
      }
    }
  }

  deviceTest("what sways by its shader moves in each frame, once whatever the number of viewpoints, unless its type says that its shadow stands") {
    val swaying = MaterialSlot("waving", Map("metres" -> 0.2), Map.empty)
    val stands = MaterialType[Wave]("waving", "Surface surface(SurfacePoint at, MaterialRow row, Wave own) { return standardSurface(at, row); }",
      VertexMovement("vec3 moved(VertexPoint at, Wave own) { return at.place; }", reach = 0.3, movesShadow = false))((_, _) => Wave(0))
    for ((materialType, isMoving) <- ArraySeq(TestTypes.waving -> true, stands -> false)) withTracked(materialType) { (scene, track, _) =>
      val node = scene.add(scene.load(ball("leaves", slot = swaying)), at(5, 0, 0))
      val around = ballAt(5, r = 1.3)
      val first = frame(scene, track)
      assert(kindsOf(scene, node) == (if (isMoving) moving else still))
      if (!isMoving) assert(first.still == Seq(around) && first.moving.isEmpty && frame(scene, track) == nothing)
      else {
        assert(first.still.isEmpty && first.ofMoving == Seq(CasterMove(around, around)))
        for (_ <- 1 to 70) assert(frame(scene, track) == first)
        device.queue.run("test/two viewpoints") { list =>
          assert(selected(list, scene, track) == first && selected(list, scene, track) == nothing)
        }
        scene.remove(node)
        assert(frame(scene, track).ofMoving == Seq(CasterMove(around, around)) && frame(scene, track) == nothing)
      }
    }
  }

  deviceTest("frames are counted by lists, not by viewpoints") {
    withTracked() { (scene, track, model) =>
      scene.framesToRest = 2
      val node = scene.add(model, at(5, 0, 0))
      frame(scene, track)
      scene.move(node, at(6, 0, 0))
      device.queue.run("test/viewpoints") { list =>
        for (i <- 0 until 5) assert(selected(list, scene, track).moving.size == (if (i == 0) 1 else 0))
      }
      assert(frame(scene, track) == nothing && kindsOf(scene, node) == moving)
      assert(frame(scene, track).still == Seq(ballAt(6)) && kindsOf(scene, node) == still)
    }
    withScene(dark, new OneVersion(0)) { scene =>
      assert(scene.framesToRest == 60)
      assert(intercept[IllegalArgumentException](scene.framesToRest = 0).getMessage == "a thing rests after 0 frames without a move: at least 1")
    }
  }

  deviceTest("what a list that is given up was told is told again, to each track by itself") {
    withTracked() { (scene, track, model) =>
      Using.resource(scene.trackCasters()) { other =>
        scene.add(model, at(20, 0, 0))
        frame(scene, track)
        frame(scene, other)
        val node = scene.add(model, at(5, 0, 0))

        def givenUp(change: => Unit): Told = {
          change
          var told = nothing
          intercept[ArithmeticException](device.queue.run("test/given up") { list =>
            told = selected(list, scene, track)
            throw new ArithmeticException
          })
          told
        }

        assert(givenUp(()) == nothing.copy(still = Seq(ballAt(5))))
        val again = givenUp(scene.move(node, at(6, 0, 0)))
        assert(again.still.toSet == Set(ballAt(5)) && again.ofMoving == Seq(CasterMove(ballAt(5), ballAt(6))))
        val submitted = frame(scene, track)
        assert(submitted.still.toSet == Set(ballAt(5)) && submitted.ofMoving == Seq(CasterMove(ballAt(5), ballAt(6))))
        assert(submitted.moving.head.slot == node.parts.head.firstSlot && frame(scene, track) == nothing)
        val ofOther = frame(scene, other)
        assert(ofOther.still == Seq(ballAt(5), ballAt(5)) && ofOther.ofMoving == submitted.ofMoving)
      }
    }
    withScene(dark, new OneVersion(0)) { scene =>
      Using.resource(scene.trackCasters()) { track =>
        intercept[ArithmeticException](device.queue.run("test/given up") { list =>
          assert(selected(list, scene, track).everything)
          throw new ArithmeticException
        })
        assert(frame(scene, track).everything && !frame(scene, track).everything)
      }
    }
  }

  deviceTest("more than is worth telling one by one is everything") {
    withTracked() { (scene, track, model) =>
      val forest = scene.add(model, FlatArray.from(ArraySeq.tabulate(70_000)(i => at(i, 0, 0))))
      assert(frame(scene, track) == nothing.copy(everything = true) && frame(scene, track) == nothing)
      scene.move(forest, 7, at(7, 1, 0))
      assert(frame(scene, track).ofMoving == Seq(CasterMove(ballAt(7), ballAt(7, 1))))
    }
  }

  deviceTest("nobody asks: all stand still. What was there and had moved before is no news, and after the last track all is still again") {
    withScene(dark, new OneVersion(0)) { scene =>
      val model = scene.load(ball())
      val node = scene.add(model, at(5, 0, 0))
      device.queue.run("test/untracked")(scene.select(_, viewpoint))
      scene.move(node, at(6, 0, 0))
      device.queue.run("test/untracked")(scene.select(_, viewpoint))
      assert(kindsOf(scene, node) == still)
      scene.move(node, at(7, 0, 0))
      scene.add(model, at(70, 0, 0))
      val track = scene.trackCasters()
      assert(frame(scene, track) == nothing.copy(everything = true) && frame(scene, track) == nothing && kindsOf(scene, node) == still)
      scene.move(node, at(8, 0, 0))
      assert(frame(scene, track).ofMoving == Seq(CasterMove(ballAt(7), ballAt(8))) && kindsOf(scene, node) == moving)
      track.close()
      track.close()
      device.queue.run("test/untracked")(scene.select(_, viewpoint))
      assert(kindsOf(scene, node) == still)
    }
  }
}

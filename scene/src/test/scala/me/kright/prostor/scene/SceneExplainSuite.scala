package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class SceneExplainSuite extends SceneSuite, ReadmeListings {
  private val zero = Pga3dPoint(0, 0, 0)
  private val viewpoint = looking(zero, 200, 200)
  private val backwards = Pga3dRotor(0, 0, 1, 0)

  private def explained(scene: Scene, node: SceneNode, viewpoint: Viewpoint = viewpoint, samples: Int = 4, stand: Int = 0, displays: ArraySeq[SeenDisplay] | Null = null)
                       (using VulkanDevice): SceneExplanation = withPicture(viewpoint, samples) { picture =>
    scene.prepare(picture.colorOverDepth.targets)
    scene.explain(viewpoint, picture, node, stand, if (displays == null) SeenDisplay.of(viewpoint) else displays)
  }

  private def verdicts(explanation: SceneExplanation): Seq[ViewVerdict] = {
    assert(explanation.toString.linesIterator.forall(_.length < 260))
    explanation.parts(0).views.map(_.verdict)
  }

  private def add(scene: Scene, mesh: Mesh, material: Material, place: Placement): SceneNode = scene.add(scene.load(Model(mesh, material)), place)

  private def requireBeyond(verdict: ViewVerdict, side: ViewSide, metres: Double): Unit = verdict match {
    case ViewVerdict.Beyond(found, by) => assert(found == side && Math.abs(by - metres) < 1e-3, verdict)
    case _ => fail(verdict.toString)
  }

  deviceTest("a thing is seen, behind another one, shows its back, or stands aside; each by one sample a pixel and by four") {
    withScene(daylight, new LodByError(pixels = 1)) { scene =>
      val wall = add(scene, TestShapes.wall(1), Material("paint"), ahead(5))
      for (samples <- ArraySeq(1, 4)) {
        val seen = explained(scene, wall, samples = samples)
        assert(seen.isSeen && verdicts(seen) == Seq(ViewVerdict.Seen))
        assert(seen.parts(0).views(0).pixel == ScreenPixel(100, 100) && Math.abs(seen.parts(0).distance - 5) < 1e-9)

        val before = add(scene, TestShapes.wall(2), Material("before"), ahead(3))
        assert(verdicts(explained(scene, wall, samples = samples)) == Seq(ViewVerdict.Covered) && verdicts(explained(scene, before, samples = samples)) == Seq(ViewVerdict.Seen))
        scene.move(before, ahead(3, x = 1.2))
        assert(verdicts(explained(scene, wall, samples = samples)) == Seq(ViewVerdict.Seen))
        scene.move(before, ahead(7))
        assert(verdicts(explained(scene, wall, samples = samples)) == Seq(ViewVerdict.Seen) && verdicts(explained(scene, before, samples = samples)) == Seq(ViewVerdict.Seen))
        scene.remove(before)

        scene.move(wall, Placement(ahead(5).pose.geometric(backwards)))
        assert(verdicts(explained(scene, wall, samples = samples)) == Seq(ViewVerdict.Pixelless))

        val radius = Math.sqrt(0.5)
        scene.move(wall, ahead(-5))
        requireBeyond(verdicts(explained(scene, wall, samples = samples)).head, ViewSide.Near, 5.1 - radius)
        val half = 0.4
        scene.move(wall, ahead(5, x = 9))
        requireBeyond(verdicts(explained(scene, wall, samples = samples)).head, ViewSide.Left, 9 * Math.cos(half) - 5 * Math.sin(half) - radius)
        scene.move(wall, ahead(5))
      }
    }
  }

  deviceTest("glass behind a wall is told from glass before it, though it leaves no depth; a marking is not asked about") {
    withScene(daylight, new LodByError(pixels = 1)) { scene =>
      add(scene, TestShapes.wall(4), Material("wall"), ahead(5))
      val pane = add(scene, TestShapes.wall(1), Material("glass", MaterialState.Blended, opacity = 0.2), ahead(3))
      assert(verdicts(explained(scene, pane)) == Seq(ViewVerdict.Seen))
      scene.move(pane, ahead(6))
      assert(verdicts(explained(scene, pane)) == Seq(ViewVerdict.Covered))
      val marking = add(scene, TestShapes.wall(1), Material("line", MaterialState.Marking(1)), ahead(5))
      assert(verdicts(explained(scene, marking)) == Seq(ViewVerdict.Drawn))
      scene.move(marking, Placement(ahead(5).pose.geometric(backwards)))
      assert(verdicts(explained(scene, marking)) == Seq(ViewVerdict.Pixelless))
    }
  }

  deviceTest("a material that is one hole leaves no pixel, and is told") {
    withScene(daylight, new LodByError(pixels = 1)) { scene =>
      val leaves = explained(scene, add(scene, TestShapes.wall(1), Material("leaves", MaterialState.CutOut(0.5), opacity = 0.3), ahead(5)))
      assert(verdicts(leaves) == Seq(ViewVerdict.Pixelless))
      assert(leaves.parts(0).notes == Seq("material 'leaves' has an opacity of 0.3, under its cut of 0.5: all of it is a hole"))
      val strange = explained(scene, add(scene, TestShapes.wall(1), Material("odd", slot = TestTypes.tiledSlot(1)), ahead(4)))
      assert(strange.parts(0).notes.exists(_.contains("is for the type 'tiled', which the scene was not given")))
    }
  }

  deviceTest("what is hidden, removed, of another scene, without a mesh or not for displays says so") {
    withScene(daylight, new LodByError(pixels = 1)) { scene =>
      val wheel = Node("wheel", ahead(5), ArraySeq(MeshPart(TestShapes.wall(1), Material("rubber"))), ArraySeq.empty)
      val car = scene.add(scene.load(new Model(Node("car", Placement.id, ArraySeq.empty, ArraySeq(Node("axle", Placement.id, ArraySeq.empty, ArraySeq(wheel)))), ArraySeq.empty)), Placement.id)
      scene.show(car.node("axle"), isShown = false)
      val hidden = explained(scene, car)
      assert((hidden.parts(0).hiddenBy.nn eq car.node("axle")) && hidden.parts(0).views.isEmpty && hidden.parts(0).version == null && !hidden.parts(0).isDrawn)
      assert(hidden.toString.startsWith("car stands at 0.00 0.00 0.00 and is hidden by `show` of car/axle\ncar/axle/wheel: 'wall' of the material 'rubber', 5.00 m from the eye"), hidden)

      scene.show(car.node("axle"))
      scene.seenIn(car, ViewKind.Mirror, ViewKind.Shadow)
      assert(verdicts(explained(scene, car)) == Seq(ViewVerdict.NotForKind(car)))
      assert(explained(scene, car).toString.contains("display 1: not drawn: `seenIn` of car leaves out displays"))

      val empty = scene.add(Placement.id, name = "seat")
      assert(explained(scene, empty).toString == "seat stands at 0.00 0.00 0.00, and there is nothing to draw at it or below it")

      scene.remove(car)
      assert(explained(scene, car).standing == NodeStanding.Removed && explained(scene, car).parts.isEmpty)
      withScene(daylight, new LodByError(pixels = 1)) { other =>
        assert(explained(other, empty).standing == NodeStanding.InAnotherScene)
      }
    }
  }

  deviceTest("the version is that of the distance, a fixed one or that of a marking, with the errors of it and of the next one") {
    withScene(daylight, new LodByError(pixels = 1)) { scene =>
      val tree = scene.load(SwitchShapes.tree())
      val root = scene.add(tree, FlatArray.from(ArraySeq(ahead(5), ahead(200))))
      val (near, far) = (explained(scene, root), explained(scene, root, stand = 1))
      for (part <- near.parts ++ far.parts) {
        val version = part.version.nn
        assert(version.choice == VersionChoice.Rule && version.pixels < 1 + 1e-3 && (version.nextPixels == null || version.nextPixels > 1 - 1e-3), version)
        assert(version.triangles == part.node.parts.find(_.mesh.mesh.name == part.mesh).get.mesh.mesh.lods(version.version).indexCount / 3)
      }
      assert(near.parts.map(_.version.nn.version).sum < far.parts.map(_.version.nn.version).sum)

      scene.fixVersion(root, 1)
      val fixed = explained(scene, root).parts.map(_.version.nn)
      assert(fixed.forall(version => version.choice == VersionChoice.Fixed(root) && version.version == Math.min(1, version.versions - 1)))
    }
  }

  deviceTest("the middle of a switch is told in eighths") {
    withScene(daylight, new OneVersion(1.5)) { scene =>
      val random = new scala.util.Random(1)
      val root = add(scene, TestParts.mesh(random, "mesh", lods = 3), Material("paint"), ahead(5))
      val version = explained(scene, root).parts(0).version.nn
      assert(version.version == 1 && version.eighths == 4 && version.toString.contains("4/8 of its samples show the next one"))
      assert(explained(scene, root, samples = 1).parts(0).version.nn.eighths == 0)
    }
  }

  deviceTest("beside the screen and behind a frame a thing is drawn and on no screen; the pixels are those of the screen") {
    withScene(daylight, new LodByError(pixels = 1)) { scene =>
      val screen = viewpoint.groups(0)
      val wide = Viewpoint(zero, ArraySeq(screen.widened(100, 100, 100, 100).copy(x = 0, y = 0)))
      val names = ArraySeq(SeenDisplay("the left one", screen))
      val wall = add(scene, TestShapes.wall(0.2), Material("paint"), ahead(5, x = -1))
      val seen = explained(scene, wall, wide, displays = names)
      assert(verdicts(seen) == Seq(ViewVerdict.Seen) && seen.parts(0).views(0).pixel == ScreenPixel(147, 100) && seen.parts(0).views(0).view == "the left one")
      scene.move(wall, ahead(5, x = -2.6))
      assert(verdicts(explained(scene, wall, wide, displays = names)) == Seq(ViewVerdict.OffScreen))
      scene.move(wall, ahead(5))
      assert(verdicts(explained(scene, wall, wide, displays = ArraySeq(SeenDisplay("behind the frame", null)))) == Seq(ViewVerdict.OffScreen))
    }
  }

  deviceTest("a thing behind the driver is drawn in the mirror, and the mirror has its name") {
    withScene(daylight, new OneVersion(0)) { scene =>
      add(scene, TestShapes.wall(1), MirrorMaterial(Material("silver")), ahead(2))
      val behind = explained(scene, add(scene, TestShapes.sphere(rings = 8), Material("behind"), ahead(-5)))
      assert(behind.parts(0).isDrawn && !behind.isSeen && behind.parts(0).views(1).view == "the mirror wall")
      assert(behind.parts(0).views(1).verdict == ViewVerdict.Drawn && !behind.parts(0).views(0).verdict.isDrawn)
    }
  }

  deviceTest("two eyes: what one of them sees is seen") {
    withScene(daylight, new LodByError(pixels = 1)) { scene =>
      val eyes = TestCameras.headset(width = 100, height = 100)
      withScope { scope =>
        val picture = scope(new HdrPicture("test", 100, 100, layers = 2))
        scene.prepare(picture.colorOverDepth.targets)
        val ball = add(scene, TestShapes.sphere(rings = 8), Material("ball"), ahead(-5, y = 1.7))
        assert(scene.explain(eyes, picture, ball).isSeen)
        scene.add(scene.load(Model(TestShapes.wall(6), Material("wall", doubleSided = true))), ahead(-3, y = 1.7))
        assert(scene.explain(eyes, picture, ball).parts(0).views(0).verdict == ViewVerdict.Covered)
      }
    }
  }

  deviceTest("a model of many parts is told by the largest, and the rest is counted") {
    withScene(daylight, new LodByError(pixels = 1)) { scene =>
      val parts = ArraySeq.tabulate(300)(i => Node(s"part $i", ahead(5 + 0.01 * i, x = if (i % 2 == 0) 0 else 100),
        ArraySeq(MeshPart(TestShapes.wall(0.1), Material(s"paint $i"))), ArraySeq.empty))
      val crowd = explained(scene, scene.add(scene.load(new Model(Node("crowd", Placement.id, ArraySeq.empty, parts), ArraySeq.empty)), Placement.id))
      assert(crowd.parts.size == 300 && crowd.parts.map(_.pixels) == crowd.parts.map(_.pixels).sortBy(-_))
      val lines = crowd.toString.linesIterator.toSeq
      assert(lines(1) == "  display 1: 1 seen, 149 behind other things, 150 not drawn" && lines.last == "and 292 smaller parts: ask about a node below", lines.take(3))
    }
  }

  deviceTest("a wrong stand and a picture that nothing is prepared for are refused by name") {
    withScene(daylight, new LodByError(pixels = 1)) { scene =>
      val wall = add(scene, TestShapes.wall(1), Material("paint"), ahead(5))
      withPicture(viewpoint, samples = 1) { picture =>
        assert(intercept[IllegalArgumentException](scene.explain(viewpoint, picture, wall, stand = 1)).getMessage.nn.contains("asked about the place 1"))
        assert(intercept[IllegalStateException](scene.explain(viewpoint, picture, wall)).getMessage.nn.contains("Scene.prepare"))
      }
    }
  }

  test("the example of questions by hand is that of DESIGN.md") {
    requireListed("scene.explain(viewpoint, picture, wheel)", "DESIGN.md")
  }

  deviceTest("a wheel and the counts by hand") {
    withScene(daylight, new LodByError(pixels = 1)) { scene =>
      withScope { scope =>
        val picture = scope(new HdrPicture("test", 200, 200))
        scene.prepare(picture.colorOverDepth.targets)
        val wheel = add(scene, TestShapes.wall(1), Material("rubber"), ahead(5))
        val said = new java.io.ByteArrayOutputStream
        Console.withOut(said) {
          val why = scene.explain(viewpoint, picture, wheel)
          if (!why.isSeen) println(why)
          val counting = scope(scene.count(viewpoint, picture))
          val counts = counting.await()
          println(counts.displays(0).triangles)
        }
        assert(said.toString.trim == "2")
      }
    }
  }
}

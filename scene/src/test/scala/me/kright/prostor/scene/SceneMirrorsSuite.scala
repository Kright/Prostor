package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dRectangle, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.{VulkanCommandList, VulkanDevice}
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

/** What mirrors of a scene show. */
class SceneMirrorsSuite extends SceneSuite, ReadmeListings {
  import TestMirrors.*

  private val zero = Pga3dPoint(0, 0, 0)
  private val silver = MirrorMaterial(Material("silver"))

  test("the example of mirrors by hand is that of DESIGN.md") {
    requireListed("scene.mirrors.draw(list, seen, picture) { draws", "DESIGN.md")
  }

  deviceTest("the driver adjusts a mirror, sees the own head in it alone, and draws a pass of the program into it") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val glass = Node("mirror_left", ahead(2), ArraySeq(MeshPart(TestShapes.wall(1), Material("mirror"))), ArraySeq.empty)
      val head = Node("driver", ahead(-1), ArraySeq(MeshPart(TestShapes.sphere(rings = 16), glowing("head"))), ArraySeq.empty)
      val carModel = new Model(Node("car", Placement.id, ArraySeq.empty, ArraySeq(glass, head)), ArraySeq.empty)
      val viewpoint = looking(zero, 200, 200)
      val state = (pose = Placement.id)

      val cabin = scene.load(carModel.withMaterials(m => if (m.name == "mirror") MirrorMaterial(m) else m))
      val driven = scene.add(cabin, state.pose)
      scene.seenIn(driven.node("driver"), ViewKind.Mirror)

      var passes = 0
      def ownPass(list: VulkanCommandList, draws: SceneDraws): Unit = passes += draws.groups.size

      def frame(): HdrTestPixels = withPicture(viewpoint) { picture =>
        scene.prepare(picture.colorOverDepth.targets)
        device.queue.run("test/mirrors") { list =>
          val seen = scene.select(list, viewpoint)
          scene.mirrors.draw(list, seen, picture) { draws => ownPass(list, draws) }
          val draws = scene.prepass(list, seen, picture)
          scene.opaque(list, draws)
          picture.resolve(list)
        }
        HdrTestPixels.of(picture)
      }

      val straight = frame()
      assert(straight.nits(100, 100).r > glow * 0.9 && passes == 1)
      val adjusted = Placement(ahead(2).pose.geometric(Pga3dRotor.rotation(Pga3dVector(0, 0, 1), Pga3dVector(1, 0, 1).normalizedByNorm)))
      scene.move(driven.node("mirror_left"), adjusted)
      assert(frame().nits(100, 100) != straight.nits(100, 100))
    }
  }

  deviceTest("a pixel of a flat mirror is what is seen from the reflected eye") {
    withScene(daylight, new OneVersion(0)) { scene =>
      addBalls(scene)
      val (width, height) = (320, 200)
      scene.add(scene.load(Model(TestShapes.wall(20), silver)), ahead(4))
      val viewpoint = looking(zero, width, height)
      scene.mirrors.scale = 1
      val sky = drawn(scene, viewpoint).save("mirror-sky")
      val seen = drawnWithMirrors(scene, viewpoint, room = 2).save("mirror")

      val window = viewpoint.groups(0).cameras(0).window
      val behind = Camera(Pga3dPoint(0, 0, 8), forward = Pga3dVector(0, 0, -1), up = Pga3dVector(0, 1, 0), window, near = 4)
      val truth = drawn(scene, Viewpoint(behind.eye, ArraySeq(ViewGroup(behind, 0, 0, width, height)))).save("mirror-truth")
      val error = meanError(seen, truth)
      info(f"error $error%.4f, of the sky alone ${meanError(sky, truth)}%.4f")
      assert(error < 0.005 && meanError(sky, truth) > 0.1)
    }
  }

  deviceTest("of nodes that are versions of one thing a mirror shows what the displays do, by the distance to the eye and not by the way of the light, with the same shares of samples") {
    withScene(dark, new OneVersion(0)) { scene =>
      scene.add(scene.load(Model(TestShapes.wall(20), silver)), ahead(4))
      val both = scene.add(Placement.id, name = "ball")
      for ((name, color) <- ArraySeq("near" -> LinearColor(1, 0, 0), "far" -> LinearColor(0, 1, 0))) {
        scene.add(scene.load(Model(TestShapes.sphere(rings = 24), glowing(name, color = color))), Placement.at(0, 0, 0, scale = 10), under = both)
      }
      scene.lod(both, NodeLod(band = 0.2, distances = ArraySeq(100), childrenAreVersions = true))
      val viewpoint = looking(zero, 100, 100)
      for ((away, ofFar) <- ArraySeq(70.0 -> 0.0, 86.0 -> 0.25, 91.0 -> 0.5, 96.0 -> 0.75, 101.0 -> 1.0, 200.0 -> 1.0)) {
        scene.move(both, Placement.at(0, 0, -away - scene.ballOf(both).nn.r))
        val nits = drawnWithMirrors(scene, viewpoint, room = 2).nits(50, 50)
        assert(nits.r + nits.g > 0.8 * glow && Math.abs(nits.g / (nits.r + nits.g) - ofFar) < 0.01, s"at $away m $nits")
      }
    }
  }

  deviceTest("in a mist what a mirror shows has the air to the glass and from it to the thing, and none of that behind the glass") {
    withScene(new Mist, new OneVersion(0)) { scene =>
      val black = Material("black", baseColor = LinearColor.black, roughness = 1)
      scene.add(scene.load(Model(TestShapes.wall(20), silver)), ahead(4))
      val viewpoint = looking(zero, 100, 100)
      // the background of this mist is as blue as an endless way through it
      val sky = drawnWithMirrors(scene, viewpoint, room = 2).nits(50, 50).b
      scene.add(scene.load(Model(TestShapes.sphere(rings = 32), black)), Placement(Pga3dTranslator.addVector(Pga3dVector(0, 0, -4)).toMotor, 1))
      val ball = drawnWithMirrors(scene, viewpoint, room = 2).nits(50, 50).b
      info(f"$sky%.1f, $ball%.1f")
      assert(Math.abs(sky - 200) < 2 && Math.abs(ball - 200 * (1 - Math.pow(2, -(4 + 7) / 10.0))) < 3)
    }
  }

  deviceTest("a mirror shows markings of the road as a drawing from behind the glass does, and lines only if a pass of the program draws them there") {
    withScene(dark, new OneVersion(0)) { scene =>
      val road = scene.load(Model(MeshShapes.terrain(cells = 4, -40, -80, 80, (_, _) => 0.0), glowing("road", color = LinearColor(0, 0, 0.2))))
      val stripe = scene.load(Model(MeshShapes.terrain(cells = 3, -0.5, -40, 38, (_, _) => 0.0), glowing("stripe", MaterialState.Marking(0), LinearColor(1, 0, 0))))
      for (model <- ArraySeq(road, stripe)) scene.add(model, TestScenes.at(0, -1.2, 0))
      val node = scene.add(scene.load(Model(TestShapes.wall(20), silver)), ahead(4))
      val viewpoint = looking(zero, 320, 200)
      withScope { scope =>
        val lines = scope(new Lines(glsl))
        lines.add(Pga3dPoint(-3, 1, -10), Pga3dPoint(3, 1, -10), LineColor.green, width = 4)
        // behind the glass
        lines.add(Pga3dPoint(-3, -1, 6), Pga3dPoint(3, -1, 6), LineColor.green, width = 4)
        val room = scope(new HdrPicture("room", 640, 400))

        def seen(from: Viewpoint, hasMirror: Boolean, inMirror: Boolean): HdrTestPixels = withPicture(from) { picture =>
          device.queue.run("test/mirrors") { list =>
            val selection = scene.select(list, from)
            if (hasMirror) scene.mirrors.draw(list, selection, room) { draws =>
              if (inMirror) lines.draw(list, from.copy(groups = draws.groups), room)
            }
            scene.opaque(list, scene.prepass(list, selection, picture))
            picture.resolve(list)
          }
          HdrTestPixels.of(picture)
        }

        scene.mirrors.scale = 1
        val glass = node.parts(0).mirror.nn.at(node.inWorld())
        val without = seen(viewpoint, hasMirror = true, inMirror = false).save("mirror-marking")
        val withLines = seen(viewpoint, hasMirror = true, inMirror = true).save("mirror-lines")
        scene.show(node, isShown = false)
        val truth = seen(reflected(viewpoint, glass), hasMirror = false, inMirror = false)
        val error = meanError(without, truth)
        val red = without.all.count((x, y) => without.nits(x, y).r > glow / 2)
        info(f"error $error%.4f, $red pixels of the stripe")
        assert(red > 500 && error < 0.01)

        val green = withLines.all.filter((x, y) => withLines.nits(x, y).g > 0)
        assert(without.all.forall((x, y) => without.nits(x, y).g == 0) && green.size > 200 && green.forall(_.y < 100), s"${green.size} pixels")
      }
    }
  }

  /** screens of 60 cm by 34 cm with 2 cm between them, turned to the viewer */
  deviceTest("a mirror across the bezel of two monitors is one picture, right on both") {
    withScene(daylight, new OneVersion(0)) { scene =>
      addBalls(scene)
      val (width, height) = (320, 180)
      val viewpoint = monitors(width, height)
      val turn = Pga3dRotor.rotation(Pga3dVector(0, 0, 1), Pga3dVector(-0.4, 0, 1).normalizedByNorm)
      val node = scene.add(scene.load(Model(TestShapes.wall(0.7), silver)), Placement(Pga3dTranslator.addVector(Pga3dVector(-0.55, 0, 0.9)).geometric(turn)))
      val glass = node.parts(0).mirror.nn.at(node.inWorld())
      val seen = drawnWithMirrors(scene, viewpoint, room = 2).save("mirror-bezel")
      assert(scene.mirrors.views.size == 1)

      scene.show(node, isShown = false)
      val without = drawn(scene, viewpoint)
      val truth = drawn(scene, reflected(viewpoint, glass)).save("mirror-bezel-truth")
      for ((group, display) <- viewpoint.groups.zipWithIndex) {
        val pairs = for (y <- 0 until height; x <- 0 until width; channel <- 0 until 3; (across, up) = onGlass(glass, group, x, y) if Math.max(across, up) < 0.97) yield {
          (seen = seen.texel(group.x + x, y, channel), truth = truth.texel(group.x + width - 1 - x, y, channel))
        }
        val error = pairs.map(pair => Math.abs(pair.seen - pair.truth)).sum / pairs.map(_.truth).sum
        info(f"display $display: ${pairs.size / 3} pixels of the mirror, error $error%.4f")
        assert(if (display == 0) pairs.isEmpty else pairs.size > 3000 && error < 0.02, s"display $display")
      }
      assert(differing(seen, without).nonEmpty)
    }
  }

  private val turns = for ((angle, name) <- ArraySeq(8.0 -> "8°", 20.0 -> "20°"); (axis, side) <- ArraySeq(Pga3dVector(0, 1, 0) -> "to the side", Pga3dVector(0.6, 0.8, 0) -> "aslant")) yield {
    (turn = Pga3dRotor.rotation(Pga3dVector(0, 0, -1), Pga3dVector(0, 0, -1) * Math.cos(Math.toRadians(angle)) + Pga3dVector.crossRightHanded(axis, Pga3dVector(0, 0, -1)) * Math.sin(Math.toRadians(angle))), name = s"$name $side")
  }

  deviceTest("a glass that is aimed shows what is seen from the eye behind the plane of the glass as it would be turned, on all displays") {
    withScene(daylight, new OneVersion(0)) { scene =>
      addBalls(scene)
      val (width, height) = (240, 160)
      val viewpoint = monitors(width, height)
      val own = Pga3dRotor.rotation(Pga3dVector(0, 0, -1), Pga3dVector(0.5, 0, -1).normalizedByNorm)
      val node = scene.add(scene.load(Model(TestShapes.wall(0.5), silver)), Placement(Pga3dTranslator.addVector(Pga3dVector(-0.35, 0, 0.9)).geometric(own)))
      for ((turn, name) <- turns) {
        scene.mirrors.turn(node, turn)
        val glass = node.parts(0).mirror.nn.at(node.inWorld(), node.mirrorAim.nn.at(node.inWorld().pose))
        val seen = drawnWithMirrors(scene, viewpoint, room = 2).save(s"mirror-aimed-$name")
        assert(scene.mirrors.views.size == 1)
        scene.show(node, isShown = false)
        val truth = drawn(scene, reflected(viewpoint, glass))
        scene.show(node, isShown = true)
        scene.mirrors.turn(node, null)
        val straight = drawnWithMirrors(scene, viewpoint, room = 2)
        for ((group, display) <- viewpoint.groups.zipWithIndex if display > 0) {
          def errorOf(picture: HdrTestPixels): Double = {
            val pairs = for (y <- 0 until height; x <- 0 until width; channel <- 0 until 3; (across, up) = onGlass(glass, group, x, y) if Math.max(across, up) < 0.96) yield {
              (picture.texel(group.x + x, y, channel), truth.texel(group.x + width - 1 - x, y, channel))
            }
            assert(pairs.size > 3000)
            pairs.map((found, right) => Math.abs(found - right)).sum / pairs.map(_._2).sum
          }
          info(f"$name, display $display: error ${errorOf(seen)}%.4f, not turned ${errorOf(straight)}%.3f")
          assert(errorOf(seen) < 0.02 && errorOf(straight) > 0.08, s"$name, display $display")
        }
      }
    }
  }

  for ((name, bend) <- ArraySeq("flat" -> 0.0, "a ball by its normals" -> 1 / 1.2)) {
    deviceTest(s"a glass that is aimed shows what it does with its mesh turned about its middle: $name") {
      withScene(daylight, new OneVersion(0)) { scene =>
        addBalls(scene)
        val viewpoint = looking(zero, 640, 400, fovY = 0.28)
        val place = ahead(0.75)
        val node = scene.add(scene.load(Model(bentMesh(0, bend, bend), silver)), place)
        def onMesh: MirrorShape = node.parts(0).mirror.nn.at(node.inWorld())
        val straight = drawnWithMirrors(scene, viewpoint, room = 2)
        val still = onMesh
        for ((turn, name) <- turns) {
          scene.mirrors.turn(node, turn)
          val aimed = drawnWithMirrors(scene, viewpoint, room = 2)
          scene.mirrors.turn(node, null)
          scene.move(node, place * Placement(turn.toMotor))
          val turned = drawnWithMirrors(scene, viewpoint, room = 2)
          val moved = onMesh
          scene.move(node, place)

          val both = aimed.all.filter { (x, y) =>
            ArraySeq(still, moved).forall { glass =>
              val (across, up) = onGlass(glass, viewpoint.groups(0), x, y)
              Math.max(across, up) < 0.96
            }
          }
          def errorOf(picture: HdrTestPixels): Double =
            both.map((x, y) => Math.abs(picture.texel(x, y, 1) - turned.texel(x, y, 1))).sum / both.map(turned.texel(_, _, 1)).sum
          info(f"$name: error ${errorOf(aimed)}%.4f, not turned ${errorOf(straight)}%.3f, ${both.size} pixels")
          assert(both.size > 20_000 && errorOf(aimed) < 0.02 && errorOf(straight) > 0.08, name)
        }
      }
    }
  }

  deviceTest("the housing around a glass that is aimed is never seen in it, and without a clearance its rim is") {
    withScene(dark, new OneVersion(0)) { scene =>
      val node = scene.add(scene.load(Model(bentMesh(0, 0, 0), silver)), ahead(0.75))
      val glass = node.parts(0).mirror.nn.at(node.inWorld())
      val rim = 0.012
      for ((x, y, wide, high) <- ArraySeq((0.09 + rim / 2, 0.0, rim, 0.12), (-0.09 - rim / 2, 0.0, rim, 0.12), (0.0, 0.06 + rim / 2, 0.18, rim), (0.0, -0.06 - rim / 2, 0.18, rim))) {
        val box = Pga3dAABB(Pga3dPoint(x - wide / 2, y - high / 2, 0.75 - rim), Pga3dPoint(x + wide / 2, y + high / 2, 0.80))
        scene.add(scene.load(Model(SolidMesh.box("rim", box), glowing("rim"))), Placement.id)
      }
      val back = Pga3dAABB(Pga3dPoint(-0.1, -0.07, 0.755), Pga3dPoint(0.1, 0.07, 0.80))
      scene.add(scene.load(Model(SolidMesh.box("back", back), glowing("back"))), Placement.id)

      // from aside the rim stands before a part of the glass
      val views = for ((eye, free) <- ArraySeq(zero -> 0.98, Pga3dPoint(-0.5, 0.1, 0.1) -> 0.8)) yield {
        val camera = Camera(eye, forward = glass.rectangle.center - eye, up = Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(0.28, 1.6), near = 0.1)
        (viewpoint = Viewpoint(eye, ArraySeq(ViewGroup(camera, 0, 0, 640, 400))), free = free)
      }

      def glowingShare(viewpoint: Viewpoint, free: Double): Double = {
        val seen = drawnWithMirrors(scene, viewpoint, room = 2)
        val pixels = seen.all.filter { (x, y) =>
          val (across, up) = onGlass(glass, viewpoint.groups(0), x, y)
          Math.max(across, up) < free
        }
        assert(pixels.size > 10_000 && scene.mirrors.views.size == 1)
        pixels.count((x, y) => seen.nits(x, y).r > 0.3 * glow).toDouble / pixels.size
      }

      val withoutClearance = for ((turn, name) <- turns; way <- ArraySeq(turn, turn.reverse); (viewpoint, free) <- views) yield {
        scene.mirrors.turn(node, way)
        assert(glowingShare(viewpoint, free) == 0, s"$name from ${viewpoint.position}")
        scene.mirrors.turn(node, way, clearance = MirrorAim.least)
        glowingShare(viewpoint, free)
      }
      info(withoutClearance.map(share => f"$share%.4f").mkString("shares of the glass without a clearance: ", ", ", ""))
      assert(withoutClearance.max > 0.01)
      assert(intercept[IllegalArgumentException](scene.mirrors.turn(scene.add(Placement.id, name = "empty"), Pga3dRotor.id)).getMessage.nn.contains("no mirror is at"))
    }
  }

  /** 18 cm by 12 cm, whose normals turn by so much in a metre along the axis at `angle` to the width, and across it */
  private def bentMesh(angle: Double, along: Double, across: Double)(using Arena): Mesh = {
    val (columns, rows) = (12, 8)
    val points = for (row <- 0 to rows; column <- 0 to columns) yield (x = 0.18 * (0.5 - column.toDouble / columns), y = 0.12 * (row.toDouble / rows - 0.5))
    val normals = points.map { at =>
      val u = (at.x * Math.cos(angle) + at.y * Math.sin(angle)) * along
      val v = (at.y * Math.cos(angle) - at.x * Math.sin(angle)) * across
      Pga3dVector(u * Math.cos(angle) - v * Math.sin(angle), u * Math.sin(angle) + v * Math.cos(angle), -1).normalizedByNorm
    }
    val quads = for (row <- 0 until rows; column <- 0 until columns; first = row * (columns + 1) + column) yield {
      Array(first, first + 1, first + columns + 2, first, first + columns + 2, first + columns + 1)
    }
    Mesh("bent", FlatArray.from(points.map(at => Pga3dPoint(at.x, at.y, 0)).to(ArraySeq)), quads.flatten.toArray, normals = FlatArray.from(normals.to(ArraySeq)))
  }

  /** what a lamp is beside its place in the glass, pixels of 0.43 mrad, the most of the middle and four corners */
  private def beside(scene: Scene, mesh: Mesh, material: Material, distance: Double, name: String, aimedBy: Pga3dRotor | Null = null)(using VulkanDevice): Double = {
    val at = Pga3dPoint(0.55, -0.12, 0.45)
    val turn = Pga3dRotor.rotation(Pga3dVector(0, 0, -1), ((zero - at).normalizedByNorm + Pga3dVector(0.2, 0, -1).normalizedByNorm).normalizedByNorm)
    val model = scene.load(Model(mesh, material))
    val node = scene.add(model, Placement(Pga3dTranslator.addVector(at.toVectorUnsafe).geometric(turn)))
    val glass = model.parameters(material.name, scene.mirrors.materialType).value.bent(
      node.parts(0).mirror.nn.at(node.inWorld(), if (aimedBy == null) null else MirrorAim(aimedBy, clearance = 0.03).at(node.inWorld().pose)))
    scene.mirrors.turn(node, aimedBy)
    val lamp = scene.load(Model(TestShapes.sphere(rings = 32), glowing("lamp")))
    val ofGlass = ArraySeq((0.1, 0.1), (0.8, 0.8), (-0.8, 0.8), (-0.8, -0.8), (0.8, -0.8))
    val places = ofGlass.map(glass.rectangle.pointAt(_, _))
    val lamps = for ((x, y) <- ofGlass) yield {
      val sent = glass.seenAt(zero, x, y, distance)
      scene.add(lamp, Placement(Pga3dTranslator.addVector(sent.toVectorUnsafe).toMotor, distance * 0.006))
    }

    val camera = Camera(zero, forward = at - zero, up = Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(0.3, 1), near = 0.1)
    val (size, perPixel) = (700, 0.3 / 700)
    val seen = drawnWithMirrors(scene, Viewpoint(zero, ArraySeq(ViewGroup(camera, 0, 0, size, size)))).save(s"mirror-$name-$distance")
    def angle(x: Double, y: Double, place: Pga3dPoint): Double =
      Math.acos(Math.min(1, camera.towards(x / size, y / size).normalizedByNorm.antiDotI((place - zero).normalizedByNorm)))

    val bright = seen.all.filter((x, y) => seen.nits(x, y).g > glow / 2).groupBy((x, y) => places.minBy(angle(x + 0.5, y + 0.5, _)))
    (lamps :+ node).foreach(scene.remove)
    places.map { place =>
      val pixels = bright(place)
      angle(pixels.map(_.x + 0.5).sum / pixels.size, pixels.map(_.y + 0.5).sum / pixels.size, place) / perPixel
    }.max
  }

  /** by calculation at most so much beside at 3 m: a glass errs at the ends of its sides the more, the more its two radii differ */
  private val glasses = ArraySeq[(name: String, atMost: Double, make: Arena ?=> (Mesh, Material))](
    (name = "flat", atMost = 1, make = (bentMesh(0, 0, 0), silver)),
    (name = "ball", atMost = 5, make = (bentMesh(0, 0, 0), MirrorMaterial(silver, radius = 1.2))),
    (name = "ball by its normals", atMost = 5, make = (bentMesh(0, 1 / 1.2, 1 / 1.2), silver)),
    (name = "toroid", atMost = 8, make = (bentMesh(0, 0, 0), MirrorMaterial(silver, radiusAcross = 1.2, radiusUp = 2.4))),
    (name = "cylinder", atMost = 14, make = (bentMesh(0, 0, 0), MirrorMaterial(silver, radiusAcross = 1.2, radiusUp = MirrorMaterial.flat))),
    (name = "cylinder on its side", atMost = 14, make = (bentMesh(0, 0, 0), MirrorMaterial(silver, radiusAcross = MirrorMaterial.flat, radiusUp = 1.2))),
    (name = "toroid askew by its normals", atMost = 8, make = (bentMesh(0.5, 1 / 1.2, 1 / 2.4), silver)))

  for (glass <- glasses) deviceTest(s"a mirror shows lamps where their light is reflected, in the middle and in the corners: ${glass.name}") {
    withScene(dark, new OneVersion(0)) { scene =>
      val (mesh, material) = glass.make
      val found = ArraySeq(3.0, 8.0, 100.0).map(distance => beside(scene, mesh, material, distance, glass.name.replace(' ', '-')))
      info(found.map(pixels => f"$pixels%.2f").mkString("pixels beside at 3, 8, 100 m: ", ", ", ""))
      assert(found(0) < glass.atMost && found(1) < 0.7 && found(2) < glass.atMost)

      for ((turn, name) <- turns) {
        val aimed = ArraySeq(3.0, 8.0, 100.0).map(distance => beside(scene, mesh, material, distance, s"${glass.name.replace(' ', '-')}-aimed", turn))
        info(aimed.map(pixels => f"$pixels%.2f").mkString(s"aimed $name: ", ", ", ""))
        assert(aimed(0) < glass.atMost && aimed(1) < 0.7 && aimed(2) < glass.atMost)
      }
    }
  }

  test("normals tell the bend of a mesh and at which angle it is") {
    Using.resource(Arena.ofShared()) { arena =>
      given Arena = arena
      val across = MirrorShape.of(bentMesh(0, 1 / 1.2, 1 / 2.4))
      assert(Math.abs(across.curvatureAcross * 1.2 - 1) < 0.01 && Math.abs(across.curvatureUp * 2.4 - 1) < 0.01)
      val askew = MirrorShape.of(bentMesh(0.5, 1 / 1.2, 0))
      assert(Math.abs(askew.leastCurvature) < 0.01 && Math.abs((askew.curvatureAcross + askew.curvatureUp) * 1.2 - 1) < 0.01)
      assert(MirrorShape.of(bentMesh(0, 0, 0)).isFlat)
    }
  }

  deviceTest("a hollow mirror is refused by its name, and taken as flat if a program says so") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val hollow = bentMesh(0, 1 / 1.2, -1 / 1.2)
      assert(intercept[IllegalArgumentException](scene.load(Model(hollow, silver))).getMessage.nn.contains("bent is a mirror hollow by its normals, of a radius of 1.2"))
      scene.load(Model(hollow, MirrorMaterial(silver, radius = MirrorMaterial.flat)))
      assert(intercept[IllegalArgumentException](MirrorMaterial(silver, radius = -3)).getMessage.nn.contains("a mirror of the radii -3.0 and -3.0 m"))
    }
  }

  deviceTest("another radius while the scene is drawn shows more of the world") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val glass = scene.load(Model(TestShapes.wall(1), silver))
      scene.add(glass, ahead(2))
      def width(): Double = {
        drawnWithMirrors(scene, looking(zero, 64, 64))
        scene.mirrors.views(0).camera.window.width
      }

      val before = width()
      val own = glass.parameters("silver", scene.mirrors.materialType)
      scene.change(own, own.value.copy(radiusAcross = 2))
      assert(width() > 2 * before)
    }
  }

  deviceTest("what no display sees has no picture, and from then on shows the sky") {
    withScene(daylight, new OneVersion(0)) { scene =>
      addBalls(scene)
      scene.add(scene.load(Model(TestShapes.wall(20), silver)), ahead(4))
      val viewpoint = looking(zero, 320, 200)
      val seen = drawnWithMirrors(scene, viewpoint)
      assert(scene.mirrors.views.size == 1)

      drawnWithMirrors(scene, looking(Pga3dPoint(0, 0, 5), 320, 200))
      assert(scene.mirrors.views.isEmpty, "from behind")
      val sky = drawn(scene, viewpoint)
      assert(differing(sky, seen).size > 10_000)
      scene.mirrors.isOn = false
      requireEqual(drawnWithMirrors(scene, viewpoint), sky, "switched off")
    }
  }

  deviceTest("half of dust is half of the reflection and lit") {
    withScene(daylight, new OneVersion(0)) { scene =>
      val dust = silver.copy(baseColor = LinearColor(0.5, 0.5, 0.5))
      val node = scene.add(scene.load(Model(TestShapes.wall(20), dust)), ahead(4))
      val viewpoint = looking(zero, 32, 32)
      val clean = drawnWithMirrors(scene, viewpoint).nits(16, 16)
      scene.change(node.parts(0).material, dust.copy(metallic = 0.5))
      val dusty = drawnWithMirrors(scene, viewpoint).nits(16, 16)
      info(s"clean $clean, dusty $dusty")
      assert(dusty.g > clean.g * 0.5 && dusty != clean)
    }
  }

  /** how far from the middle of the glass a pixel of the display looks through it, in halves of it, along both sides */
  private def onGlass(glass: MirrorShape, group: ViewGroup, x: Int, y: Int): (across: Double, up: Double) = {
    val camera = group.cameras(0)
    val ray = camera.towards((x + 0.5) / group.width, (y + 0.5) / group.height)
    val rectangle = glass.rectangle
    val share = (rectangle.center - camera.eye).antiDotI(rectangle.normal) / ray.antiDotI(rectangle.normal)
    val from = camera.eye + ray * share - rectangle.center
    def along(half: Pga3dVector): Double = if (share > 0) Math.abs(from.antiDotI(half) / half.antiDotI(half)) else Double.PositiveInfinity
    (across = along(rectangle.halfRight), up = along(rectangle.halfUp))
  }
}

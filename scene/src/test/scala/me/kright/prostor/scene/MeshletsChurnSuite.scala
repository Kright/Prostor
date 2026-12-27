package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.model.*
import me.kright.prostor.view.{HdrPicture, TestCameras}
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class MeshletsChurnSuite extends MazeFlights {
  for ((room, seed) <- ArraySeq((192, 1), (3000, 3)); samples <- ArraySeq(1, 4)) {
    displaysTest(s"the picture is that of whole things while things, levels, materials and places change at random, with room for $room pieces, $samples samples") {
      withScope { scope =>
        val random = new Random(seed)
        val scene = scope(new Scene(glsl, daylight, HdrPicture.formats(), new LodByError(pixels = 1.0, band = 0.2),
          room = small.copy(meshlets = room), leastMeshlets = TestMeshlets.least, hasMeshlets = true))
        val whole = LeveledShapes.ball()

        def level(first: Int, isCut: Boolean): Mesh = {
          val mesh = LeveledShapes.from(first, whole)
          if (isCut) TestMeshlets.cut(mesh, triangles = 6) else mesh
        }

        def material(i: Int): Material = {
          val state = if (i % 3 == 2) MaterialState.CutOut(0.5) else if (i % 7 == 6) MaterialState.Blended else MaterialState.Opaque
          Material(s"m$i", state, doubleSided = i % 2 == 0, baseColor = LinearColor(0.2 + 0.1 * (i % 7), 0.4, 0.3))
        }

        def place(): Placement = Placement(TestCameras.pose(random, 12), scale = Math.exp(random.between(-1.0, 0.7)))

        val beginnings = ArraySeq.tabulate(6) { i =>
          val mesh = level(i % 4, isCut = i % 3 != 1)
          (model = scene.load(Model(mesh, material(i))), mesh = mesh)
        }
        val roots = ArrayBuffer[SceneNode]()
        def add(): Unit = roots += scene.add(beginnings(random.nextInt(beginnings.size)).model, FlatArray.from(ArraySeq.fill(1 + random.nextInt(150))(place())))
        for (_ <- 0 until 8) add()
        val big = scene.load(Model(TestMeshlets.cut(TestShapes.sphere(rings = 100), triangles = 10), material(1)))
        roots += scene.add(big, FlatArray.from(ArraySeq.fill(2)(place())))

        def changeSomething(): Unit = random.nextInt(6) match {
          case 0 => add()
          case 1 => scene.remove(roots.remove(random.nextInt(roots.size)))
          case 2 =>
            val (model, mesh) = beginnings(random.nextInt(beginnings.size))
            scene.change(scene.loadLevels(model, ArraySeq((of = mesh, now = level(random.nextInt(4), random.nextBoolean()))), ArraySeq.empty))
          case 3 =>
            val painted = beginnings(random.nextInt(beginnings.size)).model.materials(0)
            scene.change(painted, material(random.nextInt(12)).copy(name = painted.value.name))
          case 4 => scene.show(roots(random.nextInt(roots.size)), isShown = random.nextBoolean())
          case _ =>
            val root = roots(random.nextInt(roots.size))
            scene.move(root, random.nextInt(root.standCount), TestCameras.pose(random, 3))
        }

        withPicture(TestCameras.cockpit(Pga3dMotor.id, width = 333, height = 205), samples) { picture =>
          scene.prepare(picture.colorOverDepth.targets)
          var (triangles, ofPieces) = (0L, 0L)
          for (frame <- 0 until 8) {
            for (_ <- 0 until 3) changeSomething()
            val viewpoint = TestCameras.cockpit(TestCameras.pose(random, 4), width = 333, height = 205)

            def shown(cullsMeshlets: Boolean, skipsCovered: Boolean): Shown = {
              scene.cullsMeshlets = cullsMeshlets
              scene.skipsCovered = skipsCovered
              frameOf(scene, viewpoint, picture)
            }

            val all = shown(cullsMeshlets = false, skipsCovered = false)
            for ((cullsMeshlets, skipsCovered) <- ArraySeq((true, false), (true, true), (false, true), (true, true))) {
              val other = shown(cullsMeshlets, skipsCovered)
              for (eye <- all.pixels.indices) requireEqual(all.pixels(eye), other.pixels(eye), s"frame $frame, eye $eye, pieces $cullsMeshlets, skips $skipsCovered")
              if (cullsMeshlets && !skipsCovered) {
                triangles += trianglesOf(all.seen)
                ofPieces += trianglesOf(other.seen)
              }
            }
          }
          info(s"$triangles triangles, $ofPieces by pieces")
          assert((ofPieces < triangles) == hasCount)
        }
      }
    }
  }
}

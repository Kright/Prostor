package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.*
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

/** [[Scene.cullsMeshlets]] with the pieces that the import makes. */
class ImportedMeshletsSuite extends MazeFlights {
  private def withCut[T](sizes: SceneSizes, hasMeshlets: Boolean = true)(body: Scene => T)(using VulkanDevice): T = withScope { scope =>
    body(scope(new Scene(glsl, daylight, HdrPicture.formats(), new LodByError(pixels = 1, band = 0.2), room = sizes, leastMeshlets = TestMeshlets.least, hasMeshlets = hasMeshlets)))
  }

  private val materials = for (doubleSided <- ArraySeq(false, true); state <- ArraySeq(MaterialState.Opaque, MaterialState.CutOut(0.5))) yield
    Material(s"$state $doubleSided", state, doubleSided, baseColor = LinearColor(0.9, 0.4, 0.3), baseColorMap = if (state == MaterialState.Opaque) null else StreetShapes.leaves)

  for ((samples, far) <- ArraySeq((1, 5.0), (4, 1e5))) {
    deviceTest(s"rocks and balls in the versions of the import, mirrored ones too, $far m from zero, are the same bit for bit in two pictures by turns, with much room and little, $samples samples") {
      val random = new Random(11)
      val middle = Pga3dVector(far, -0.3 * far, 0.7 * far)
      for (room <- ArraySeq(1 << 18, 640)) withCut(small.copy(meshlets = room)) { scene =>
        for (material <- materials; mesh <- ArraySeq(SwitchShapes.lumps(rings = 40), SwitchShapes.lumps(rings = 24).transformed(AffineSplit.mirrorX), TestShapes.sphere(rings = 24))) {
          scene.add(scene.load(TestMeshlets.imported(mesh, material)), FlatArray.from(ArraySeq.fill(20) {
            Placement(Pga3dTranslator.addVector(middle).geometric(TestCameras.pose(random, 6)), scale = Math.exp(random.between(-2.0, 1.0)))
          }))
        }
        val views = ArraySeq.tabulate(8) { i =>
          val (width, height) = if (i % 2 == 0) (330, 220) else (517, 131)
          val camera = Camera(Pga3dTranslator.addVector(middle).geometric(TestCameras.pose(random, 5)), fovY = random.between(0.2, 1.5), aspect = width.toDouble / height)
          Viewpoint(camera.eye, ArraySeq(ViewGroup(if (i % 3 == 2) camera.fromAfar(6) else camera, x = 0, y = 0, width, height)))
        }
        withPicture(views(0), samples)(first => withPicture(views(1), samples) { second =>
          scene.prepare(first.colorOverDepth.targets)

          def shown(cullsMeshlets: Boolean, skipsCovered: Boolean): ArraySeq[Shown] = {
            scene.cullsMeshlets = cullsMeshlets
            scene.skipsCovered = skipsCovered
            for (i <- views.indices; _ <- 0 until 2) yield frameOf(scene, views(i), if (i % 2 == 0) first else second)
          }.to(ArraySeq)

          val whole = shown(cullsMeshlets = false, skipsCovered = false)
          for (skipsCovered <- ArraySeq(false, true)) {
            val pieces = shown(cullsMeshlets = true, skipsCovered)
            for (i <- whole.indices) requireEqual(whole(i).pixels(0), pieces(i).pixels(0), s"room $room, frame $i, skips $skipsCovered")
            val (ofPieces, ofWhole) = (pieces.map(frame => trianglesOf(frame.seen)).sum, whole.map(frame => trianglesOf(frame.seen)).sum)
            assert(ofPieces > 0 && (!hasCount || ofPieces < ofWhole))
            info(s"room $room, skips $skipsCovered: $ofPieces of $ofWhole triangles")
          }
        })
      }
    }
  }

  deviceTest("a pixel is asked what stands there, and the answer is that of a scene without pieces, to the place on the triangle") {
    val viewpoint = looking(Pga3dPoint(0, 0, 0), 300, 200)
    val pixels = for (x <- 5 until 300 by 29; y <- 5 until 200 by 27) yield (x, y)
    val rocks = for (material <- materials) yield TestMeshlets.imported(SwitchShapes.lumps(rings = 40), material)

    def picked(hasMeshlets: Boolean, skipsCovered: Boolean): Seq[ArraySeq[(Int, Int, Pga3dPoint, Double)]] = withCut(small, hasMeshlets) { scene =>
      val random = new Random(3)
      val nodes = for (rock <- rocks) yield scene.add(scene.load(rock), FlatArray.from(ArraySeq.fill(12) {
        at(random.between(-4.0, 4.0), random.between(-2.5, 2.5), random.between(4.0, 14.0), scale = random.between(0.3, 1.0))
      }))
      scene.skipsCovered = skipsCovered
      drawn(scene, viewpoint)
      for ((x, y) <- pixels) yield Using.resource(scene.pick(viewpoint, x, y, ArraySeq.empty))(_.await()).map(hit => (nodes.indexOf(hit.node), hit.stand, hit.place, hit.pixels))
    }

    val plain = picked(hasMeshlets = false, skipsCovered = false)
    assert(plain.count(_.nonEmpty) > pixels.size / 4)
    for (skipsCovered <- ArraySeq(false, true)) assert(picked(hasMeshlets = true, skipsCovered) == plain)
  }
}

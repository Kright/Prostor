package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dSphere}
import me.kright.prostor.view.*
import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.importer.{ImportSettings, ModelImport}
import me.kright.prostor.vulkan.VulkanFeature
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.nio.file.{Files, Path}
import java.util.concurrent.Executors
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Models that `tools/models` fetches, as files bring them, in the light of a sun and a plain sky. */
class ModelPictureSuite extends MaterialSuite {
  private val sun = DirectionalLight(Pga3dVector(0.55, 0.6, 0.6).normalizedByNorm, Illuminance(80_000, 74_000, 64_000))
  private val environment = new PlainEnvironment(Radiance(5000, 7000, 11000), Radiance(3000, 2600, 2100), sun)

  private val fovY = 0.5

  for ((name, aside) <- ArraySeq("FlightHelmet" -> Pga3dVector(0.25, 0.12, 1), "Lantern" -> Pga3dVector(0.5, 0.15, 1))) {
    deviceTest(s"$name is drawn, the whole of it") {
      val file = Path.of("../.tools/models", name, s"$name.gltf")
      val found = if (Files.exists(file)) file else file.resolveSibling(s"$name.glb")
      if (!Files.exists(found)) cancel(s"there is no $found, run tools/models")
      val model = Using.resource(Executors.newFixedThreadPool(4)) { executor =>
        ModelImport.prepare(GltfReader.read(found), executor, ImportSettings(compress = device.has(VulkanFeature.TextureCompressionBc)))
      }
      withDraws(environment) { draws =>
        withScope { scope =>
          val picture = scope(new HdrPicture("test", width = 1280, height = 1280, samples = 4))
          picture.exposure = Exposure.ofEv100(14)
          draws.prepare(picture.colorOverDepth.targets)
          val things = draws.things(model)
          val box = things.map(thing => Pga3dAABB(Pga3dSphere(thing.at(thing.mesh.mesh.sphere.center), thing.mesh.mesh.sphere.r * thing.at.scale))).reduce(_.union(_))
          val center = box.center
          val radius = 0.52 * box.halfSize.norm
          val camera = lookingAt(center, from = center + aside.normalizedByNorm * (radius / Math.sin(fovY / 2)))
          val viewpoint = Viewpoint(camera, picture)
          device.queue.run("test/model")(draws.draw(_, viewpoint, picture, things))
          val seen = HdrTestPixels.of(picture).save(name)
          val empty = background(draws, viewpoint, picture)
          val covered = seen.all.count((x, y) => seen.nits(x, y) != empty.nits(x, y)) / seen.all.size.toDouble
          info(f"$covered%.2f of the picture, ${things.size} things")
          assert(covered > 0.12 && covered < 0.8)
          assert(seen.all.forall((x, y) => seen.nits(x, y).g.isFinite))
        }
      }
    }
  }

  private def lookingAt(point: Pga3dPoint, from: Pga3dPoint): Camera = {
    val ahead = (point - from).normalizedByNorm
    val level = Pga3dVector(ahead.x, 0, ahead.z).normalizedByNorm
    val turn = Pga3dRotor.rotation(level, ahead).geometric(Pga3dRotor.rotation(Pga3dVector.z, level))
    Camera(Pga3dTranslator.addVector(from.toVectorUnsafe).geometric(turn), fovY, aspect = 1)
  }
}

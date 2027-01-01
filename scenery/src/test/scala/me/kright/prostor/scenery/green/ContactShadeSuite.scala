package me.kright.prostor.scenery.green

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.{AppSettings, HeadlessRun, ProstorApp, ProstorAppTests}
import me.kright.prostor.model.*
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.{VulkanFormat, VulkanPhysicalDevice, VulkanValidation}

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** The shade of a car on a street without the car, looked at from above. */
class ContactShadeSuite extends ProstorAppTests {
  private val (width, height) = (160, 160)

  /** the light of the middle of the shade and of the street far from it, cd/m² */
  private def seen(card: VulkanPhysicalDevice, sky: Radiance, sun: Illuminance): (under: Double, beside: Double) =
    Using.resource(new ProstorApp("test", width, height, new HeadlessRun(Int.MaxValue, loadsAtOnce = true), environment = new PlainEnvironment(sky, sky, DirectionalLight(Pga3dVector(0, 1, 0), sun)),
      types = ArraySeq(ContactShade.materialType), validation = VulkanValidation.Core, card = sameAs(card), executor = _.run(), cache = null, startWith = _ => AppSettings(color = VulkanFormat.Rgba16Float))) { app =>
      import app.given
      app.build("street") {
        val corners = FlatArray(Pga3dPoint(-20, 0, 20), Pga3dPoint(20, 0, 20), Pga3dPoint(20, 0, -20), Pga3dPoint(-20, 0, -20))
        Model(Mesh("street", corners, Array(0, 1, 2, 0, 2, 3)), Material("street", baseColor = LinearColor(0.075, 0.075, 0.074), roughness = 0.9, diffuseRoughness = 0.8))
      }
      app.build("shade")(Model(Node("shade", parts = ArraySeq(CarShape.Hatchback.shade.part))))
      app.exposure = 1
      val camera = new FlyingCamera(Pga3dPoint(0, 15, 0.01))
      camera.lookAt(Pga3dPoint(0, 0, 0))
      for (_ <- 0 until 4) {
        assert(app.nextFrame())
        app.draw(app.look(camera.pose, fovY = 1.0))
      }
      val pixels = HdrTestPixels.of(app.picture)
      (under = pixels.nits(width / 2, height / 2).g, beside = pixels.nits(5, 5).g)
    }

  cardTest("under a car the light of the sky is nearly gone") { card =>
    val (under, beside) = seen(card, sky = Radiance(3000, 3000, 3000), sun = Illuminance(0, 0, 0))
    info(f"$under%.1f cd/m² under it, $beside%.1f beside")
    assert(beside > 100 && under < 0.2 * beside)
  }

  cardTest("the light of the sun is as it was: its shadow is there already") { card =>
    val (under, beside) = seen(card, sky = Radiance(0, 0, 0), sun = Illuminance(80000, 80000, 80000))
    info(f"$under%.1f cd/m² under it, $beside%.1f beside")
    assert(beside > 100 && Math.abs(under / beside - 1) < 0.05)
  }
}

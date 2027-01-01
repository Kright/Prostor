package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.{HeadlessRun, ProstorApp}
import me.kright.prostor.view.HdrTestPixels
import me.kright.prostor.vulkan.VulkanValidation

import scala.util.Using

class PlantsSuite extends NatureTests {
  cardTest("a plant of one's own stands still until it is blown, and sways from then on") { card =>
    Using.resource(new ProstorApp("test", 320, 320, new HeadlessRun(Int.MaxValue, dt = 0.5), types = Plants.types, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      val plant = app.build("plant")(Plants.model(PlantKind.birch))
      val wind = new Wind(app, x = 12)
      val camera = new FlyingCamera(Pga3dPoint(0, 8, -14))
      def picture(): HdrTestPixels = {
        for (_ <- 0 until 2) {
          assert(app.nextFrame())
          wind.follow()
          app.draw(app.look(camera.pose))
        }
        HdrTestPixels.of(app.picture)(using app.device)
      }
      def changed(): Int = {
        val (before, after) = (picture(), picture())
        before.all.count((x, y) => Math.abs(before.texel(x, y, 1) - after.texel(x, y, 1)) > 0.1 * before.texel(x, y, 1))
      }

      val still = changed()
      Plants.blow(app.scene, plant.model.nn, wind)
      val blown = changed()
      info(s"$still and $blown pixels of ${320 * 320}")
      assert(still < 100 && blown > 2000)
    }
  }
}

package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.{HeadlessRun, ProstorApp}
import me.kright.prostor.vulkan.VulkanAllocationTests

import scala.collection.immutable.ArraySeq
import scala.util.Using

class NatureAllocationSuite extends NatureTests, VulkanAllocationTests {
  cardTest("all of a nature, once it is there, costs a turn of the loop a small object at most") { card =>
    val land = Land((x, z) => 6 + 5 * Math.sin(x / 40) - 0.02 * z, water = 0, cover = (x, _) => if (x > 20) 0.8 else 0)
    val camera = new FlyingCamera(Pga3dPoint(0, land.height(0, 0) + 3, 0), yaw = 0.5, pitch = -0.15)
    Using.resource(new ProstorApp("test", 640, 360, new HeadlessRun(Int.MaxValue), types = Nature.types, card = sameAs(card), cache = null)) { app =>
      val nature = new Nature(app, land, NatureLook(woods = WoodsLook(kinds = ArraySeq(PlantKind.birch -> 1.0), end = 200), stones = StonesLook(end = 100)))
      while (!nature.isReady) {
        assert(app.nextFrame())
        val view = app.look(camera.pose)
        nature.follow(view)
        app.draw(view)
      }
      val view = app.look(camera.pose)
      requireAtMost(bytes = 64) { _ =>
        nature.follow(view)
        app.device.queue.flush()
      }
    }
  }
}

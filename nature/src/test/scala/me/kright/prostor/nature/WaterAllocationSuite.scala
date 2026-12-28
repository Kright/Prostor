package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.vulkan.VulkanAllocationTests

class WaterAllocationSuite extends NatureTests, VulkanAllocationTests {
  cardTest("water that is there costs a turn of the loop no garbage") { card =>
    val beach = Land((x, _) => -0.05 * x, water = 0, cover = (_, _) => 0)
    withGround(card, beach, types = Water.types) { (app, ground) =>
      val water = new Water(app, ground.windows, new Wind(app, x = 5, z = 0))
      val camera = new FlyingCamera(Pga3dPoint(5, 2, 0), yaw = 1.5, pitch = -0.1)
      for (_ <- 0 until 5) {
        assert(app.nextFrame())
        val view = app.look(camera.pose)
        ground.follow(view)
        water.follow(view)
        app.draw(view)
      }
      assert(water.isReady)
      val view = app.look(camera.pose)
      requireQuiet { _ =>
        water.follow(view)
        app.device.queue.flush()
      }
    }
  }
}

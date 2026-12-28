package me.kright.prostor.nature

import me.kright.prostor.vulkan.VulkanAllocationTests

class GroundAllocationSuite extends NatureTests, VulkanAllocationTests {
  cardTest("a ground that is there costs a turn of the loop no garbage") { card =>
    val land = Land(Lands.hills(high = 30, seed = 3))
    withGround(card, land) { (app, ground) =>
      val camera = over(land, 0, 0, up = 5)
      for (_ <- 0 until 2) turn(app, ground, camera)
      val view = app.look(camera.pose)
      requireQuiet { _ =>
        ground.follow(view)
        app.device.queue.flush()
      }
    }
  }
}

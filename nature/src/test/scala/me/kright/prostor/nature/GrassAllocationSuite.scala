package me.kright.prostor.nature

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.vulkan.VulkanAllocationTests

import scala.collection.immutable.ArraySeq

class GrassAllocationSuite extends NatureTests, VulkanAllocationTests {
  cardTest("grass that is there costs a turn of the loop no garbage, with wheels on it") { card =>
    val land = Land(Lands.hills(high = 30, seed = 3))
    withGround(card, land, types = Grass.types) { (app, ground) =>
      val grass = new Grass(app, ground.windows, new Wind(app))
      val camera = over(land, 0, 0, up = 2)
      for (_ <- 0 until 4) turn(app, ground, camera, grass)
      assert(grass.isReady)
      val view = app.look(camera.pose)
      val wheels = FlatArray.from(ArraySeq.tabulate(12)(i => Pga3dPoint(i, land.height(i, 3), 3)))
      requireQuiet { _ =>
        grass.press(wheels, radius = 0.4)
        grass.follow(view)
        app.device.queue.flush()
      }
    }
  }
}

package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.vulkan.VulkanAllocationTests

import scala.collection.immutable.ArraySeq

class WoodsAllocationSuite extends NatureTests, VulkanAllocationTests {
  cardTest("a wood and stones that are there, and questions to them, cost a turn of the loop no garbage") { card =>
    val land = Land(Lands.hills(high = 30, seed = 3), cover = (_, _) => 0.8)
    withGround(card, land, types = Woods.types ++ Stones.types) { (app, ground) =>
      val woods = new Woods(app, land, WoodsLook(kinds = ArraySeq(PlantKind.birch -> 1.0), end = 300, tallAt = (_, _, _, at) => 1 - 0.01 * at.height), ground = ground.windows)
      val stones = new Stones(app, land)
      val camera = over(land, 0, 0, up = 5)
      for (_ <- 0 until 2) turn(app, ground, camera)
      val view = app.look(camera.pose)
      val body = Pga3dPoint(0, -100, 0)
      var highest = 0.0
      requireQuiet { _ =>
        woods.follow(view)
        stones.follow(view)
        woods.near(10, 5, radius = 40)(plant => highest = Math.max(highest, plant.place.y))
        stones.near(10, 5, radius = 40)(stone => highest = Math.max(highest, stone.place.y))
        val _ = woods.push(body)
        app.device.queue.flush()
      }
      assert(highest > 0)
    }
  }
}

package me.kright.prostor.light

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.model.{LinearColor, Node, Placement}
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanAllocationTests, VulkanDevice, VulkanGlslSuite}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

class LightingAllocationSuite extends VulkanGlslSuite, VulkanAllocationTests {
  private val posts = 100
  private val ofLamps = LampShadows(megabytes = 8, texelsAFrame = 1 << 18)

  /** no picture is drawn, only the maps */
  private def drive(settings: LightSettings)(measure: (Int => Unit) => Unit)(using VulkanDevice): Unit = withScope { scope =>
    given Arena = scope(Arena.ofShared())
    val floor = scope(new LitFloor(glsl, new TestSuns(ArraySeq(TestSuns.sun(TestSuns.at(0.5)))), settings))
    val lights = floor.lights

    def lamp(name: String, place: Placement): Node = {
      Node(name, place, ArraySeq(floor.box(name, Pga3dPoint(-0.1, -0.1, -0.1), Pga3dPoint(0.1, 0.1, 0.1), LinearColor.white)), ArraySeq.empty)
    }

    val hull = Pga3dAABB(Pga3dPoint(-0.5, 0.5, -2), Pga3dPoint(0.5, 1, 1.8))
    val car = floor.add(Node("car", Placement.id, ArraySeq(floor.box("car", hull.min, hull.max)), ArraySeq(lamp("left", Placement.at(0.4, 0.7, 2)), lamp("right", Placement.at(-0.4, 0.7, 2)))), Placement.id)
    lights.add(LitFloor.spot, floor.add(lamp("post", Placement.id), (0 until posts).map(i => LitFloor.above(3, 5 * i))*))
    val low = Lamp(Beam.cone(5000, 0.2, 0.5), LampColor.white, reach = 50)
    lights.add(low, car, "left", shinesThrough = car)
    val right = lights.add(low, car, "right", shinesThrough = car)
    lights.add(low.copy(reach = 10), car, "right")
    lights.addPreciseBox(car, hull)

    val places = ArraySeq.tabulate(256)(i => Placement.at(0, 0, 0.2 * i).pose)
    val viewpoints = places.map(pose => Viewpoint(pose.origin + Pga3dVector(0, 60, 0), floor.viewpoint.groups))
    measure { frame =>
      val i = Math.abs(frame % 510 - 255)
      floor.scene.move(car, places(i))
      right.factor = if (i % 8 < 4) 1 else 0
      lights.update()
      device.queue.run("test/frame")(list => lights.draw(list, floor.scene.select(list, viewpoints(i)), floor.maps)).await()
    }
  }

  deviceTest("a car with two headlamps, one of which blinks, drives past a hundred lamps: a frame allocates nothing") {
    drive(LightSettings(sun = null, lamps = ofLamps))(requireQuiet(_))
  }

  deviceTest("a frame with the sun and a cabin besides allocates nothing") {
    drive(LightSettings(sun = SunShadows(side = 512, levels = 5), lamps = ofLamps))(requireQuiet(_))
  }
}

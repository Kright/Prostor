package me.kright.prostor.light

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{Camera, ViewGroup, Viewpoint}
import me.kright.prostor.light.shadow.ShadowAtlas
import me.kright.prostor.model.{Node, Placement}
import me.kright.prostor.vulkan.{VulkanGlslSuite, VulkanNeeds}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** a device that takes 64 MB */
class LightShortMemorySuite extends VulkanGlslSuite {
  override protected def needs: VulkanNeeds = VulkanNeeds(stagingBytes = 1 << 20, heapBytes = 64L << 20)

  deviceTest("the sun has no maps if all do not fit, lamps have those there is memory for, once it is free again too, and each is told once") {
    Using.resource(Arena.ofShared()) { arena =>
      given Arena = arena
      val suns = new TestSuns(ArraySeq(TestSuns.sun(Pga3dVector(0, 1, 0))))
      Using.resource(new LitFloor(glsl, suns, LightSettings(precise = null), side = 16)) { floor =>
        val alive = device.lifetimes.live.size
        val posts = floor.add(Node("post", Placement.id, ArraySeq.empty, ArraySeq.empty), (0 until 80).map(i => LitFloor.above(2, 1.5 * i - 60))*)
        val lamps = floor.lights.add(Lamp(Beam.point(1000), LampColor.white, reach = 10), posts)
        floor.frames(300)
        val maps = floor.maps.lamps.nn
        val megabytes = maps.bytes >> 20
        assert(floor.maps.sun == null && megabytes >= 8 && megabytes < 50)
        assert(maps.report.withoutMap == 0 && maps.report.waiting == 0 && maps.report.smaller > 0 && maps.lamps.forall(_.isDrawn))
        assert(floor.told.size == 2, floor.told)
        assert(floor.told(0).startsWith("light.sun.side = 2048: ") && floor.told(1).startsWith("light.lamps.megabytes = 128: the maps have "))
        assert(floor.told.forall(_.contains("VK_ERROR_OUT_OF_DEVICE_MEMORY")))

        lamps.close()
        floor.maps.settings = LightSettings(sun = SunShadows(side = 512), lamps = LampShadows(megabytes = 8), precise = null)
        floor.lights.add(LitFloor.spot, LitFloor.down)
        floor.frames(200)
        assert(floor.maps.sun != null && floor.maps.lamps.nn.refused == null && floor.maps.bytes > 0 && floor.told.size == 2, floor.told)
        floor.maps.close()
        device.queue.flush().await()
        assert(device.lifetimes.live.size <= alive + 40)
      }
    }
  }

  deviceTest("a lamp in a box has a map of 2048 from the very list in which there is no memory for one of 4096") {
    val precise = PreciseShadows(megabytes = 40, lampSide = 4096)
    val eye = Viewpoint(Pga3dPoint(0, 0, 0), ArraySeq(ViewGroup(Camera(Pga3dMotor.id, fovY = 0.8, aspect = 1.6), 0, 0, 1280, 800)))
    Using.resources(new ShadowAtlas("test/others", pageLimit = 4), new LampScene(glsl, LampShadows(megabytes = 8, side = 128), precise = precise)) { (others, scene) =>
      for (_ <- 0 until 4) others.take(2048)
      scene.light.still.put(0, LitFloor.spot, Placement.at(0, 6, 0).pose.geometric(TestNight.facing(Pga3dVector(0, -1, 0))))
      for (_ <- 0 until 3) {
        scene.boxes.ask(Placement.id, Pga3dAABB(Pga3dPoint(-0.95, -0.95, -0.95), Pga3dPoint(0.95, 0.95, 0.95)), priority = 0)
        scene.frame(eye)
        assert(scene.boxes.lamps.count == 1 && scene.boxes.lamps(0).map.side == 2048 && scene.boxes.tiles.atlas.mostSide == 2048 && scene.boxes.withoutMap == 0)
      }
      assert(scene.boxes.smaller == 1)
    }
  }
}

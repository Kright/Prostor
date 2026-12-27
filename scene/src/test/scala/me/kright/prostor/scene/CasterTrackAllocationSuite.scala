package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.vulkan.{VulkanAllocationTests, VulkanDevice}

import scala.collection.immutable.ArraySeq
import scala.util.Using

class CasterTrackAllocationSuite extends SceneSuite, VulkanAllocationTests {
  deviceTest("a frame in which a hundred things move, come to rest and sway is told to two tracks and allocates nothing once warm") {
    withScene(dark, new OneVersion(0), TestTypes.waving) { scene =>
      val places = FlatArray.from(ArraySeq.tabulate(100)(i => at(3 * i, 0, 0)))
      val slot = scene.add(scene.load(Model(TestShapes.wall(1), Material("wall"))), places).parts.head.firstSlot
      val leaves = Material("leaves", slot = MaterialSlot("waving", Map("metres" -> 0.2), Map.empty))
      scene.add(scene.load(Model(TestShapes.wall(1), leaves)), FlatArray.from(ArraySeq.tabulate(100)(i => at(3 * i, 5, 0))))
      scene.framesToRest = 3
      device.queue.run("test/first")(scene.select(_, looking(Pga3dPoint(0, 0, 0), 64, 40)))
      Using.resource(scene.trackCasters()) { track =>
        Using.resource(scene.trackCasters()) { other =>
          val motion = scene.tables.objects.casters
          var told = 0L
          requireQuiet { frame =>
            if (frame % 8 == 0) motion.move(slot, 100)
            motion.tell(frame + 1)
            take(track, other)
            told += track.still.size + other.moving.size
          }
          assert(told > 0)
        }
      }
    }
  }

  private def take(track: CasterTrack, other: CasterTrack)(using VulkanDevice): Unit = device.queue.run("test/frame") { list =>
    track.take(list)
    other.take(list)
  }.await()
}

package me.kright.prostor.light

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.{Placement, SeenArea}
import me.kright.prostor.sky.SkyEnvironment
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

class FarLampsAllocationSuite extends VulkanGlslSuite, VulkanAllocationTests {
  for ((name, displays) <- ArraySeq("one display" -> 1, "three displays" -> 3)) {
    deviceTest(s"a frame of a viewer who moves before a hundred lamps, which move and turn too, allocates once warm the views of its displays and nothing for a lamp: $name") {
      withScope { scope =>
        val farLamps = scope(new FarLamps(glsl, scope(new SkyEnvironment(glsl))))
        val pictures = scope(new BeamPictures)
        val picture = scope(new HdrPicture("test", width = 96, height = 32))
        val way = ArraySeq.tabulate(64) { i =>
          val pose = Pga3dTranslator.addVector(Pga3dVector(0.1 * i, 2, 0.3 * i)).geometric(Pga3dRotor(Math.cos(0.1 * i), 0, Math.sin(0.1 * i), 0))
          val cockpit = TestCameras.cockpit(pose, 32, 32)
          cockpit.copy(groups = cockpit.groups.take(displays))
        }
        val bulb = me.kright.prostor.light.Lamp(Beam.cone(4000, inner = 1.1, outer = 1.3), LampColor.ofKelvin(3000), reach = 30)
        val low = me.kright.prostor.light.Lamp(Beam.picture(direction => 10_000 * direction.z, width = 1.4, height = 0.5))
        val poses = Array.tabulate[Pga3dMotor](164)(i => TestCameras.pose(new Random(i), limit = 300))
        val lamps = new FrameLamps
        val lens = SeenArea.disc(0.2)

        def ofLamps(list: VulkanCommandList, viewpoint: Viewpoint, frame: Int): Unit = {
          list.render(picture.cleared)(_ => ())
          lamps.write(list, viewpoint, count = 100) { i =>
            val lamp = if (i % 2 == 0) bulb else low
            LampRow.of(lamp, pictures(lamp.beam), Placement(poses(i + frame % 64)), lens, factor = 0.5)
          }
          farLamps.draw(list, viewpoint, picture, lamps)
        }

        // a GpuView of a display is 0.7 KB, an object a lamp would be 1.6 or more
        requireAtMost(bytes = 800 * displays)(frame => device.queue.run("test/frame")(ofLamps(_, way(frame % 64), frame)).await())
      }
    }
  }
}

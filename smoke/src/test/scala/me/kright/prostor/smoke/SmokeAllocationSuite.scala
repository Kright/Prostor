package me.kright.prostor.smoke

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.glsl.{GlslReplacement, ReplacingCompiler}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

class SmokeAllocationSuite extends VulkanGlslSuite, VulkanAllocationTests {
  for ((hasLamps, farthest) <- Seq((false, 280.0), (true, 280.0), (false, 1500.0))) deviceTest(s"a frame with smoke of a car${if (hasLamps) " in the light of lamps" else ""}, seen up to $farthest m, for an eye that goes on, allocates nothing once warm") {
    withScope { scope =>
      val motion = new SmokeMotion(4096)
      val car = new TestCalls(motion, 0)
      val black = TestSmoke.black
      // the shaders do nothing: llvmpipe would take minutes, and it is the CPU that is asked
      val idle = SmokeGlsl.shaders(TestSmoke.black.glsl).distinctBy(_.name).map(shader => new GlslReplacement(shader.name, "void main() {}"))
      val environment = scope(new SmokeEnvironment(motion, TestSmoke.black, if (hasLamps) TestLamps.glsl else null, new ReplacingCompiler(glsl, idle)))
      environment.settings = SmokeSettings(farthest = farthest)
      // the same angles from other places
      val displays = Array.tabulate(16)(i => TestSmoke.display(Pga3dPoint(0.01 * i, 1.5, -14)))
      var frame = 0
      requireQuiet { _ =>
        car.tell()
        motion.advance(1.0 / 60)
        frame += 1
        val display = displays(frame % displays.length)
        val ticket = device.queue.run("test/frame") { list =>
          environment.write(list, display)
          // nothing reads the lamps
          if (hasLamps) environment.draw(list, light = black.write(list, display))
        }
        ticket.await()
      }
      assert(motion.size > 100)
    }
  }
}

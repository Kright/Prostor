package me.kright.prostor.engine

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.vulkan.VulkanFeature

import scala.util.Using

class AppPaceSuite extends ProstorAppTests {
  cardTest("the work of the program is in the time of the CPU, the wait for a limit of frames is not, and both are in the frames a second") { card =>
    Using.resource(headlessApp(card, frames = Int.MaxValue, width = 64, height = 40)) { app =>
      val pace = new AppPace(app)
      def shownWith(work: Long, wait: Long): (rate: Double, cpu: Double) = {
        val until = System.nanoTime() + 1_200_000_000L
        // on a busy machine the first frame may take longer
        while (System.nanoTime() < until || (pace.rate.toString == "–" && System.nanoTime() < until + 30_000_000_000L)) {
          assert(app.nextFrame())
          app.waitedNs += AppPaceSuite.sleep(wait)
          AppPaceSuite.sleep(work)
          pace.draw()
          app.draw(app.look(Pga3dMotor.id))
        }
        (pace.rate.toString.toDouble, pace.cpu.toString.toDouble)
      }

      shownWith(work = 0, wait = 0)
      val waiting = shownWith(work = 0, wait = 100)
      val working = shownWith(work = 100, wait = 0)
      assert(waiting.rate <= 10 && working.rate <= 10)
      assert(working.cpu >= 100 && waiting.cpu < working.cpu - 50, s"$waiting, $working")
      if (app.device.has(VulkanFeature.Timestamps)) assert(pace.gpu.toString.toDouble >= 0)
    }
  }
}


private object AppPaceSuite {
  /** @return nanoseconds it took */
  def sleep(milliseconds: Long): Long = {
    val from = System.nanoTime()
    Thread.sleep(milliseconds)
    System.nanoTime() - from
  }
}

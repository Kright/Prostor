package me.kright.prostor.light

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.GlslDeviceSuite
import me.kright.prostor.light.lamp.LampGridPair
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.mutable
import scala.util.Random

class LampGridPairSuite extends GlslDeviceSuite {
  private def volume(random: Random): LampVolume = {
    LampVolume(Pga3dPoint(random.between(-300.0, 300.0), random.between(0.0, 10.0), random.between(-300.0, 300.0)), random.between(5.0, 40.0), Pga3dVector(0, -1, 0), cosine = 0.3)
  }

  deviceTest("whatever comes and goes while a grid is filled, the one that takes its place has the lamps of when that began, and says which have changed") {
    withScope { scope =>
      val random = new Random(1)
      val wanted = mutable.HashMap[Int, LampVolume]()
      var begun, shown = Map[Int, LampVolume]()
      var waiting: Runnable | Null = null
      val pair = scope(new LampGridPair(LampGrid.roomOfStill, task => {
        assert(waiting == null)
        waiting = task
        begun = wanted.toMap
      }))
      var swaps = 0
      for (step <- 0 until 2000) {
        for (_ <- 0 until random.nextInt(4)) {
          val number = random.nextInt(60)
          if (random.nextInt(3) == 0) {
            pair.remove(number)
            wanted.remove(number)
          } else {
            wanted(number) = volume(random)
            pair.put(number, wanted(number))
          }
        }
        if (waiting != null && random.nextInt(3) == 0) {
          waiting.nn.run()
          waiting = null
        }
        val before = pair.ready
        val renewed = mutable.HashSet[Int]()
        pair.update(Pga3dPoint(random.nextInt(20), 2, 0))(renewed += _)
        if (pair.ready ne before) {
          swaps += 1
          // one that nobody has begun for long is done by who waits
          waiting = null
          assert((shown.keySet ++ begun.keySet).filter(number => shown.get(number) != begun.get(number)).subsetOf(renewed), s"step $step")
          shown = begun
        }
        for (number <- 0 until 60) assert(Option.when(pair.ready.has(number))(pair.ready.volumes(number)) == shown.get(number), s"step $step, $number")
      }
      assert(swaps > 300)
    }
  }
}

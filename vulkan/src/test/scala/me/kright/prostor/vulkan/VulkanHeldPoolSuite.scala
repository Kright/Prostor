package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.mutable.ArrayBuffer

class VulkanHeldPoolSuite extends VulkanDeviceSuite {
  private def bufferPool(scope: CloseableScope, onGivenUp: VulkanCommandList => Unit)(using VulkanDevice): VulkanHeldPool[VulkanBuffer[Int]] =
    scope(new VulkanHeldPool[VulkanBuffer[Int]](() => new VulkanBuffer[Int]("test/held", 1), onGivenUp))

  deviceTest("a list gets another thing than those it holds, and the next list the first one again") {
    withScope { scope =>
      val pool = bufferPool(scope, _ => fail("no list was given up"))
      device.queue.run("first") { list =>
        val one = pool.freeFor(list)
        assert(pool.give(one, list) && !pool.give(one, list))
        val other = pool.freeFor(list)
        assert(other ne one)
        assert(pool.give(other, list))
      }
      device.queue.run("second") { list =>
        assert(pool.freeFor(list) eq pool(0))
        assert(pool.give(pool(0), list))
      }
      assert(pool.size == 2)
    }
  }

  deviceTest("a list that is given up is told once, however many things it held, and holds none after it") {
    withScope { scope =>
      val told = ArrayBuffer[String]()
      val pool = bufferPool(scope, list => told += list.label)
      val unwanted = device.queue.record("unwanted") { list =>
        pool.give(pool.freeFor(list), list)
        pool.give(pool.freeFor(list), list)
      }
      unwanted.close()
      assert(told.toSeq == Seq("unwanted"))
      assert(pool.size == 2)
      device.queue.run("next")(list => assert(pool.give(pool.freeFor(list), list)))
    }
  }
}

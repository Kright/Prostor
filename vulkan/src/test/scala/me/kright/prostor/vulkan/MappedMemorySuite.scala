package me.kright.prostor.vulkan

import org.scalatest.funsuite.AnyFunSuiteLike

import java.lang.foreign.{Arena, ValueLayout}
import scala.util.Using

class MappedMemorySuite extends AnyFunSuiteLike {
  private val lent = Arena.global().allocate(64, 16)

  private def waitsForAll(isGuarded: Boolean): Boolean = {
    def once(): Unit = new MappedMemory(lent.address, 64, isGuarded).close()

    once()
    Using.resource(new DeafThread) { other =>
      once()
      !other.isDeaf
    }
  }

  test("a close waits for no other thread, but for a guarded one") {
    assert(!waitsForAll(isGuarded = false))
    assert(waitsForAll(isGuarded = true))
  }

  test("after the close the memory is refused, and a guarded segment that was kept is too") {
    for (isGuarded <- Seq(false, true)) {
      val memory = new MappedMemory(lent.address, 64, isGuarded)
      val kept = memory.segment
      kept.set(ValueLayout.JAVA_INT, 0, 5)
      memory.close()
      intercept[IllegalStateException](memory.segment)
      if (isGuarded) intercept[IllegalStateException](kept.get(ValueLayout.JAVA_INT, 0))
    }
  }

  test("without validation the loop frees staging, lists, readbacks and buffers while another thread answers nobody") {
    val instance = try new VulkanInstance("unguarded", VulkanValidation.Off) catch {
      case e: VulkanException => cancel(e.getMessage)
    }
    Using.resource(instance) { vulkan =>
      if (vulkan.devices.isEmpty) cancel("no device of Vulkan on this machine")
      Using.resource(new VulkanDevice(vulkan, VulkanNeeds(stagingBytes = 1024))) { device =>
        given VulkanDevice = device

        def round(): Unit = {
          val written = new VulkanBuffer[Int]("test/written", 4096, VulkanMemory.CpuWrite)
          val readback = new VulkanReadback("test/readback", 4096L * 4)
          for (_ <- 0 until 20) device.uploads.write(written.all)(identity)
          device.queue.run("test/large list") { list =>
            for (_ <- 0 until 40) list.write[Int](20_000)(identity)
            list.read(written.all, readback)
          }
          readback.await()
          written.close()
          readback.close()
          device.queue.flush().await()
          device.lifetimes.collect()
        }

        for (_ <- 0 until 3) round()
        Using.resource(new DeafThread) { other =>
          for (_ <- 0 until 10) round()
          assert(other.isDeaf)
        }
        assert(device.lifetimes.waitingCount == 0)
      }
    }
  }
}

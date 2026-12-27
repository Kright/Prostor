package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanGlslSuite.*
import me.kright.prostor.vulkan.VulkanTestData.*
import me.kright.prostor.vulkan.struct.*

import java.util.concurrent.{LinkedBlockingQueue, TimeUnit}
import scala.util.Random

class VulkanTransientsSuite extends VulkanGlslSuite {
  deviceTest("values, one inside another too, are read by the shader as they were written; each address is a multiple of 16") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[HopPush](
        "if (i == 0) push.to.at[0] = push.hop.at[0].numbers.at[2] + push.hop.at[0].next.at[1].numbers.at[1];")))
      val result = scope(new VulkanBuffer[Int]("test/result", 1))
      val image = scope(new VulkanImage(VulkanImageInfo("test/image", VulkanFormat.Rgba8, 1, 1)))
      device.queue.run("test/nested") { list =>
        val none: GpuAddress[Hop] = list.write(Hop(list.write(1), GpuAddress(list.transients.addressOf(0)), image.whole.texture))
        val hop = list.write(Hop(
          numbers = list.write(3)(i => 10 * i),
          next = list.write(2)(k => Hop(list.write(2)(i => 100 * k + 7 * i), none, image.whole.texture)),
          picture = image.whole.texture))
        assert((0 until list.transients.blockCount).forall(list.transients.addressOf(_) % 16 == 0))
        list.writes(result).compute("read") { compute =>
          compute.bind(program)
          compute.push(HopPush(hop, result.output))
          compute.dispatch(1, 1, 1)
        }
      }
      assert(read(result.all) == Seq(20 + 107))
    }
  }

  deviceTest("lists of four threads, many in flight at once and each longer than its memory at first, keep their values apart") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[AddPush](add)))
      val threads = 4
      val rounds = 60
      val most = 30_000
      val lists = new LinkedBlockingQueue[(list: VulkanCommandList, result: VulkanReadback, expected: Seq[Int])]()
      val gate = scope(new VulkanTestGate)
      val recorders = Seq.tabulate(threads)(seed => new VulkanTestThread(s"recorder $seed")({
        val random = new Random(seed)
        for (round <- 0 until rounds) {
          val counts = Seq.fill(3)(1 + random.nextInt(most))
          val target = new VulkanBuffer[Int]("test/target", counts.sum)
          val result = new VulkanReadback("test/result", target.all.bytes)
          val base = seed * 100_000_000 + round * 1_000_000
          val list = device.queue.record(s"test/$seed") { list =>
            val sources = counts.map(count => list.write(count)(i => base + count + i))
            list.writes(target).compute("copy") { compute =>
              compute.bind(program)
              for ((count, k) <- counts.zipWithIndex) {
                compute.push(AddPush(sources(k), GpuOutput(target.output.bits + 4L * counts.take(k).sum), count, added = k))
                compute.dispatch(groups(count), 1, 1)
              }
            }
            list.read(target.all, result)
          }
          target.close()
          lists.add((list, result, counts.zipWithIndex.flatMap((count, k) => Seq.tabulate(count)(i => base + count + i + k))))
        }
      }))

      def submit(count: Int): Seq[(result: VulkanReadback, expected: Seq[Int])] = Seq.fill(count) {
        val next = lists.poll(20, TimeUnit.SECONDS)
        assert(next != null, "a recorder has stopped")
        device.queue.submit(next.list)
        (next.result, next.expected)
      }

      val held = gate.holding(submit(12))
      for ((result, expected) <- held ++ submit(threads * rounds - held.size)) {
        assert(ints(result.await()) == expected)
        result.close()
      }
      recorders.foreach(_.join())
      device.queue.flush().await()
    }
  }

  cardTest("a list that wrote more than its memory holds keeps one buffer that holds it all, and gives the rest back") { card =>
    withScope { scope =>
      given device: VulkanDevice = scope(new VulkanDevice(card.instance, on = card))
      def owned: Long = device.allocator.heaps.map(_.ownBytes).sum
      val before = owned
      val bytes = 10 * 10_000 * 4
      def frame(): Unit = device.queue.run("test/long") { list =>
        for (_ <- 0 until 10) list.write(10_000)(i => i)
      }.await()

      for (_ <- 0 until 3) frame()
      val settled = owned
      for (_ <- 0 until 10) frame()
      info(s"${settled - before} bytes for $bytes")
      assert(owned == settled && settled - before >= bytes && settled - before < 2 * bytes)
    }
  }

  deviceTest("no values have an address of their own, and a pass takes it") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[AddPush](add)))
      val result = scope(new VulkanBuffer[Int]("test/result", 1))
      device.queue.run("test/empty") { list =>
        val none = list.write(0)(i => i)
        val one = list.write(1)(_ => 7)
        assert(none.bits != 0 && none.bits != one.bits)
        list.writes(result).compute("copy") { compute =>
          compute.bind(program)
          compute.push(AddPush(one, result.output, count = 1, added = 1))
          compute.dispatch(1, 1, 1)
          compute.push(AddPush(none, result.output, count = 0, added = 5))
          compute.dispatch(1, 1, 1)
        }
      }
      assert(read(result.all) == Seq(8))
    }
  }

  deviceTest("nothing is written for less than no values, after the end, or from another thread; a value that throws leaves the list as it was") {
    val list = device.queue.begin("test/list")
    assert(intercept[IllegalArgumentException](list.write(-1)(i => i)).getMessage == "the list \"test/list\" writes -1 of int")
    intercept[IllegalStateException](list.write(3)(i => if (i == 1) throw new IllegalStateException("broken") else i))
    list.write(5f)
    new VulkanTestThread("other")(assert(intercept[IllegalStateException](list.write(5f)).getMessage.contains("is called from"))).join()
    list.end()
    assert(intercept[IllegalStateException](list.write(5f)).getMessage == "the list \"test/list\" is Recorded, nothing more is recorded into it")
    list.close()
  }
}

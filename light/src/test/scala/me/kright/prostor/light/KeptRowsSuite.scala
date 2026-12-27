package me.kright.prostor.light

import me.kright.prostor.view.GlslDeviceSuite
import me.kright.prostor.light.lamp.{KeptNumbers, KeptRows, LampNumbers}
import me.kright.prostor.vulkan.{VulkanReadback, VulkanTestData}
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.ValueLayout
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class KeptRowsSuite extends GlslDeviceSuite {
  deviceTest("each list finds all rows as they are, whichever have changed, however many there are by now, and after lists that never ran") {
    withScope { scope =>
      val rows = scope(new KeptRows[Int]("test/rows"))
      val random = new Random(1)
      val values = ArrayBuffer[Int]()
      for (step <- 0 until 300) {
        if (step % 20 == 0) for (_ <- 0 until random.nextInt(60)) {
          values += random.nextInt()
          rows.change(values.length - 1)
        }
        for (_ <- 0 until random.nextInt(5) if values.nonEmpty) {
          val number = random.nextInt(values.length)
          values(number) = random.nextInt()
          rows.change(number)
        }
        var asked = 0
        val readback = new VulkanReadback("test/rows", Math.max(4L * values.length, 4))
        val list = device.queue.record("test/rows") { list =>
          rows.send(list, values.length) { number =>
            asked += 1
            values(number)
          }
          if (values.nonEmpty) list.read(rows.kept.slice(0, values.length), readback)
        }
        if (step % 7 == 3) list.close()
        else {
          device.queue.submit(list).await()
          if (values.nonEmpty) assert(ArraySeq.from(readback.await().toArray(ValueLayout.JAVA_INT)) == values, s"step $step")
          if (step % 7 == 1 && step % 20 > 0) assert(asked <= 5 * 17, s"step $step")
        }
        readback.close()
      }
      assert(values.length > 256)
    }
  }

  deviceTest("a list that has the rows and is to have others gets those as well, and what it has stays as it was") {
    withScope { scope =>
      val rows = scope(new KeptRows[Int]("test/rows"))
      val numbers = scope(new KeptNumbers("test/numbers"))
      val (one, other) = (new LampNumbers, new LampNumbers)
      for ((all, value) <- Seq(one -> 1, other -> 2)) all.all(all.take(1)) = value
      var value = 5
      for (i <- 0 until 3) rows.change(i)
      for (step <- 0 until 3) {
        device.queue.run("test/rows") { list =>
          val (first, again) = (rows.send(list, 3)(_ => value), rows.send(list, 3)(_ => value))
          assert(first.bits == again.bits && numbers.send(list, one).bits == numbers.send(list, one).bits)
          value += 1
          rows.change(1)
          assert(rows.send(list, 3)(_ => value).bits != first.bits && numbers.send(list, other).bits != numbers.send(list, one).bits)
        }.await()
        assert(VulkanTestData.read(rows.kept.slice(0, 3)) == (if (step == 0) Seq(5, 5, 5) else Seq(5, 5 + step, 5)))
      }
    }
  }
}

package me.kright.prostor.scene

import me.kright.prostor.scene.gpu.RecordBatch
import me.kright.prostor.vulkan.DeafThread
import org.scalatest.funsuite.AnyFunSuiteLike

import scala.util.Using

class RecordBatchSuite extends AnyFunSuiteLike {
  private def filled(count: Int): RecordBatch[Int] = {
    val batch = new RecordBatch[Int]
    for (i <- 0 until count) {
      batch.reserveOne()
      batch.slots(i) = i
      batch.records(i) = 3 * i
      batch.count += 1
    }
    batch
  }

  test("a batch that grows keeps its changes, and waits for no other thread") {
    filled(5000)
    Using.resource(new DeafThread) { other =>
      val batch = filled(5000)
      assert(other.isDeaf)
      for (i <- 0 until 5000) assert(batch.slots(i) == i && batch.records(i) == 3 * i)
    }
  }
}

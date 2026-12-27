package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.scene.gpu.{GrowingBuffer, ObjectBounds, ObjectExtra, ObjectPlace, RecordChanges}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.{ints, read, withScope}
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq
import scala.util.Random

class RecordChangesSuite extends VulkanGlslSuite {
  private inline def changesOf[T](scope: CloseableScope, count: Int)(using GpuStruct[T], VulkanDevice): RecordChanges[T] = {
    scope(RecordChanges(scope(GrowingBuffer.of[T]("test/records", count)), glsl))
  }

  private def zeros(changes: RecordChanges[Int])(using VulkanDevice): Unit = {
    changes.records.write(0, changes.records.count)(_.fill(0))
    device.queue.flush()
  }

  private def scattering(changes: RecordChanges[?]*)(using VulkanDevice): VulkanCommandList = {
    device.queue.record("test/scatter")(RecordChanges.scatter(_, changes.to(ArraySeq)))
  }

  /** with all changes */
  private def newest(changes: RecordChanges[Int])(using VulkanDevice): Seq[Int] = withScope { scope =>
    val readback = scope(new VulkanReadback("test/read", changes.records.count * 4L))
    device.queue.run("test/read") { list =>
      RecordChanges.scatter(list, ArraySeq(changes))
      list.read(changes.records.complete(list).all, readback)
    }
    ints(readback.await())
  }

  deviceTest("random changes of two kinds against arrays, of 16 bytes and of 48, over lists that run, throw or are closed, while the buffers grow") {
    withScope { scope =>
      val random = new Random(1)
      val extras = changesOf[ObjectExtra](scope, 1000)
      val places = changesOf[ObjectPlace](scope, 1000)
      var room = 1000
      var expectedExtras = ArraySeq.empty[ObjectExtra]
      var expectedPlaces = ArraySeq.empty[ObjectPlace]
      def change(slot: Int): Unit = {
        val extra = ObjectExtra(random.nextFloat(), random.nextInt(), random.nextInt(), slot)
        val place = ObjectPlace(IVec3(slot, random.nextInt(), 2), slot + 1, Pga3dVector(0.25, 0.5, slot), 3, Pga3dRotor(1, 2, 3, slot))
        extras(slot) = extra
        places(slot) = place
        expectedExtras = expectedExtras.updated(slot, extra)
        expectedPlaces = expectedPlaces.updated(slot, place)
      }

      def grow(): Unit = {
        val before = expectedExtras.size
        room = before + random.nextInt(2000) + 1
        extras.records.reserve(room)
        places.records.reserve(room)
        expectedExtras ++= ArraySeq.fill(room - before)(ObjectExtra(0, 0, 0, 0))
        expectedPlaces ++= ArraySeq.fill(room - before)(ObjectPlace(IVec3(0, 0, 0), 0, Pga3dVector.zero, 0, Pga3dRotor.id))
        for (slot <- before until room) change(slot)
      }

      for (_ <- 0 until 30) {
        if (random.nextInt(3) == 0 || room == 1000) grow()
        for (_ <- 0 until random.nextInt(500)) change(if (random.nextBoolean()) random.nextInt(50) else random.nextInt(room))
        random.nextInt(4) match {
          case 0 => scattering(extras, places).close()
          case 1 => intercept[IllegalStateException](device.queue.run("test/broken") { list =>
            RecordChanges.scatter(list, ArraySeq(extras, places))
            throw new IllegalStateException("broken")
          })
          case _ => device.queue.submit(scattering(extras, places))
        }
      }

      val (extrasRead, placesRead) = (scope(new VulkanReadback("test/extras", room * 16L)), scope(new VulkanReadback("test/places", room * 48L)))
      device.queue.run("test/read") { list =>
        RecordChanges.scatter(list, ArraySeq(extras, places))
        list.read(extras.records.complete(list).slice(0, room), extrasRead)
        list.read(places.records.complete(list).slice(0, room), placesRead)
      }
      val (foundExtras, foundPlaces) = (GpuArray[ObjectExtra](extrasRead.await()), GpuArray[ObjectPlace](placesRead.await()))
      for (slot <- 0 until room) {
        assert(foundExtras(slot) == expectedExtras(slot), s"slot $slot")
        assert(foundPlaces(slot) == expectedPlaces(slot), s"slot $slot")
      }
    }
  }

  deviceTest("a slot changed again is sent once, with its last record; a list without changes has no bracket") {
    withScope { scope =>
      val changes = changesOf[Int](scope, 8)
      zeros(changes)
      for (i <- 0 until 1000) changes(i % 7) = i
      assert(changes.size == 7)
      val list = scattering(changes)
      assert(list.record.rowCount == 1 && list.record.labelOf(0) == "changes")
      assert(changes.size == 0)
      device.queue.submit(list)
      assert(newest(changes) == Seq(994, 995, 996, 997, 998, 999, 993, 0))

      val empty = scattering(changes)
      assert(empty.record.rowCount == 0)
      device.queue.submit(empty)
    }
  }

  deviceTest("lists given up give their changes back, whichever goes first, and what was changed after them holds") {
    for (order <- Seq(0, 1, 2).permutations) withScope { scope =>
      val changes = changesOf[Int](scope, 6)
      zeros(changes)
      val lists = for (round <- 1 to 3) yield {
        changes(0) = round
        changes(round) = 10 * round
        scattering(changes)
      }
      changes(1) = 7
      changes(4) = 8
      order.foreach(lists(_).close())
      assert(changes.size == 5)
      assert(newest(changes) == Seq(3, 7, 20, 30, 8, 0), s"$order")
    }
  }

  deviceTest("one list sent and the next one given up: only the changes of that come back") {
    withScope { scope =>
      val changes = changesOf[Int](scope, 4)
      zeros(changes)
      changes(0) = 1
      changes(1) = 1
      val first = scattering(changes)
      changes(1) = 2
      changes(2) = 2
      val second = scattering(changes)
      device.queue.submit(first)
      second.close()
      assert(changes.size == 2)
      assert(newest(changes) == Seq(1, 2, 2, 0))
    }
  }

  deviceTest("a slot that is forgotten keeps what an upload puts there: its change was waiting, or comes back from a list given up") {
    withScope { scope =>
      val changes = changesOf[Int](scope, 5)
      zeros(changes)
      for (slot <- 0 until 4) changes(slot) = 10 + slot
      changes.forget(1)
      changes.forget(1000)
      val unwanted = scattering(changes)
      changes(4) = 14
      changes.forget(2)
      unwanted.close()
      changes.records.write(1, 2)(_.fill(0))
      assert(newest(changes) == Seq(10, 0, 0, 13, 14))
    }
  }

  deviceTest("more changes than one dispatch takes") {
    withScope { scope =>
      val count = 65_535 * 64 + 100
      val changes = changesOf[Int](scope, count)
      for (i <- 0 until count) changes(i) = -i
      val found = newest(changes)
      assert(found.indices.forall(i => found(i) == -i))
    }
  }

  deviceTest("a record whose making throws changes nothing, and a slot below 0 is refused by the label") {
    withScope { scope =>
      val changes = changesOf[ObjectBounds](scope, 8)
      intercept[IllegalArgumentException] {
        changes(3) = ObjectBounds(IVec3(0, 0, 0), 1, Pga3dVector.zero, ObjectBounds.chain(1 << 20, 0, 0))
      }
      assert(changes.size == 0)
      val refused = intercept[IllegalArgumentException] {
        changes(-1) = ObjectBounds(IVec3(0, 0, 0), 1, Pga3dVector.zero, 0)
      }
      assert(refused.getMessage == "test/records: a change of the record -1")
    }
  }
}

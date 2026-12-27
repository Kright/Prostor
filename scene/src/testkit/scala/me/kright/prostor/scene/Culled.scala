package me.kright.prostor.scene

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.scene.cull.{ChosenVersion, DrawnObject, ObjectGroups}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuArray, GpuStruct}

import scala.collection.immutable.ArraySeq
import scala.reflect.ClassTag

/** all commands of a bucket in a list, those too that are not written */
final case class CulledRow(list: Int, bucket: Int, isSwitching: Boolean, length: Int, commands: ArraySeq[DrawIndexed]) derives CanEqual {
  /** what a device draws, with the count or without it */
  def shown(hasCount: Boolean): ArraySeq[DrawIndexed] = if (hasCount) commands.take(length) else commands.filter(_ != DrawIndexed(0, 0, 0, 0, 0))
}


/** A selection and its draws as the GPU has left them, read by the CPU. */
final class Culled(val viewpoint: Viewpoint, val views: ArraySeq[CullView], val samples: Int, val chosen: ArraySeq[ChosenVersion],
                   seenBits: ArraySeq[Int], allLists: Int, val rows: ArraySeq[CulledRow], val drawn: ArraySeq[DrawnObject]) {
  val listCount: Int = views.map(_.list).max + 1

  def isSeen(list: Int, slot: Int): Boolean = {
    (seenBits(2 * (slot / 64 * allLists + list) + slot % 64 / 32) >>> (slot % 32) & 1) != 0
  }

  /** the objects of a list in the order they are drawn, those in the middle of a switch twice */
  def drawnIn(list: Int, hasCount: Boolean): ArraySeq[Int] = {
    for {
      row <- rows if row.list == list
      command <- row.shown(hasCount)
      i <- 0 until command.instanceCount
    } yield DrawnObject.objectNumber.of(drawn((command.firstInstance & (1 << 26) - 1) + i).bits)
  }
}


/** Ordered in `list`, and there once the list is done. */
final class CulledReadback(scope: CloseableScope, list: VulkanCommandList, seen: SceneSelection, draws: SceneDraws, views: ArraySeq[CullView])
                          (using VulkanDevice) {
  private val viewpoint = seen.viewpoint
  private val samples = draws.samples
  private val rows = for {
    of <- 0 until draws.listCount
    bucket <- 1 to seen.bucketCount if seen.objectCountOf(bucket) > 0
    isSwitching <- Seq(false, true)
  } yield (of, bucket, isSwitching, read(draws.lengthOf(of, bucket, isSwitching)), read(draws.commandsOf(of, bucket, isSwitching)))
  private val allLists = draws.allLists
  private val groups = ObjectGroups.countFor(seen.objectCount)
  private val chosen = if (groups == 0) null else read(seen.chosen.buffer.slice(0, seen.objectCount))
  private val bits = if (groups == 0) null else read(draws.seen.buffer.slice(0, draws.seenWords))
  private val drawn = if (groups == 0) null else read(draws.drawn.buffer.slice(0, groups * draws.listCount * 64))

  def await(): Culled = new Culled(viewpoint, views, samples, of[ChosenVersion](chosen), of[Int](bits), allLists,
    rows.map { (list, bucket, isSwitching, length, commands) =>
      CulledRow(list, bucket, isSwitching, of[Int](length).head, of[DrawIndexed](commands))
    }.to(ArraySeq),
    of[DrawnObject](drawn))

  private def read(part: VulkanBufferPart): VulkanReadback = {
    val to = scope(new VulkanReadback("test/culled", part.bytes))
    list.read(part, to)
    to
  }

  private inline def of[T](readback: VulkanReadback | Null)(using GpuStruct[T], ClassTag[T]): ArraySeq[T] = {
    if (readback == null) ArraySeq.empty
    else {
      val elements = GpuArray[T](readback.await())
      ArraySeq.tabulate(elements.size)(elements(_))
    }
  }
}

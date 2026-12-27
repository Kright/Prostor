package me.kright.prostor.scene

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.scene.cull.{ChosenVersion, DrawnObject}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuArray, GpuStruct}

import scala.collection.immutable.ArraySeq
import scala.reflect.ClassTag

/** What a [[ShadowCuller]] has written into `list`, read by the CPU once that is done. */
final class CulledShadows(scope: CloseableScope, list: VulkanCommandList, draws: ShadowDraws)(using device: VulkanDevice) {
  private val views = draws.size
  private val rows = draws.rowCount
  private val firsts = draws.firstCommands.clone()
  private val chosenRead = read(draws.selection.chosen.buffer.all)
  private val countsRead = read(draws.counts.buffer.all)
  private val commandsRead = read(draws.commands.buffer.all)
  private val drawnRead = read(draws.drawn.buffer.all)

  lazy val chosen: ArraySeq[ChosenVersion] = of[ChosenVersion](chosenRead)
  private lazy val counts = of[Int](countsRead)
  private lazy val commands = of[DrawIndexed](commandsRead)
  private lazy val drawn = of[DrawnObject](drawnRead)

  /** all commands a device draws for a map, and the objects of each */
  def of(view: Int): Seq[(command: DrawIndexed, objects: Seq[Int])] = {
    for {
      row <- view * rows until (view + 1) * rows
      written = commands.slice(firsts(row), firsts(row + 1))
      command <- if (device.has(VulkanFeature.DrawIndirectCount)) written.take(counts(row)) else written.filter(_ != DrawIndexed(0, 0, 0, 0, 0))
    } yield (command, (0 until command.instanceCount).map(i => drawn(command.firstInstance + i)).map(objectOf))
  }

  private def objectOf(drawn: DrawnObject): Int = {
    require(DrawnObject.eighths.of(drawn.bits) == 0)
    DrawnObject.objectNumber.of(drawn.bits)
  }

  private def read(part: VulkanBufferPart): VulkanReadback = {
    val to = scope(new VulkanReadback("test/culled", part.bytes))
    list.read(part, to)
    to
  }

  private inline def of[T](readback: VulkanReadback)(using GpuStruct[T], ClassTag[T]): ArraySeq[T] = {
    val elements = GpuArray[T](readback.await())
    ArraySeq.tabulate(elements.size)(elements(_))
  }
}

package me.kright.prostor.glsl

import me.kright.prostor.vulkan.{VulkanProgram, VulkanSpirv}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Programs with other texts, made by [[ReplacingCompiler.change]] and waiting beside those that draw. */
final class ShaderChange private[prostor](onTaken: () => Unit) extends AutoCloseable {
  private val programs = ArrayBuffer[(before: VulkanProgram, next: VulkanProgram)]()

  /** of programs that are drawn otherwise after [[take]] */
  def size: Int = programs.size

  private[prostor] def add(before: VulkanProgram, stages: ArraySeq[VulkanSpirv]): Unit = programs += ((before, before.remade(stages)))

  /** From here on all is drawn with the new texts. Between two frames, on the thread that records them; it compiles nothing but the pipelines that
   * others have asked for meanwhile, and if one of these cannot be made nothing has changed. */
  def take(): Unit = {
    for ((before, next) <- programs) before.prepare(next)
    for ((before, next) <- programs) before.become(next)
    programs.clear()
    onTaken()
  }

  /** what is not taken is freed */
  override def close(): Unit = {
    programs.foreach(_.next.close())
    programs.clear()
  }
}

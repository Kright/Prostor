package me.kright.prostor.engine

import me.kright.prostor.glsl.{GlslReplacement, ReplacingCompiler, ShaderChange}
import me.kright.prostor.loading.WorkBeside
import me.kright.prostor.vulkan.VulkanDevice

import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq

/** Takes the shaders of a device from one set of replacements to another: an executor compiles, and [[update]] takes it between two frames, all at
 * once. All is called on the thread of the frames.
 *
 * @param isAtOnce the next [[update]] compiles and takes it, so two runs are the same */
private[engine] final class ShadersChange(glsl: ReplacingCompiler, executor: Executor, isAtOnce: Boolean)(using device: VulkanDevice) extends AutoCloseable {
  /** null when what was asked for is drawn, or was given up */
  private var asked: ArraySeq[GlslReplacement] | Null = null
  private val work = new WorkBeside[ShaderChange](executor, isAtOnce)
  private var ofWork: ArraySeq[GlslReplacement] | Null = null
  private var whyNot: Throwable | Null = null
  /** of what lives on the device when it was last looked for programs made with the texts before; -1 before the first change */
  private var seenChanges = -1L

  /** what was asked for, or what is drawn if nothing else is */
  def wanted: ArraySeq[GlslReplacement] = if (asked != null) asked.nn else glsl.replacements

  def isGoingOn: Boolean = asked != null || isMaking

  def failure: Throwable | Null = whyNot

  def ask(replacements: ArraySeq[GlslReplacement]): Unit = {
    asked = replacements
    whyNot = null
  }

  /** whether something is being compiled for it */
  def isMaking: Boolean = work.isGoingOn

  /** once a frame, before it */
  def update(mayBegin: Boolean): Unit = {
    takeMade()
    if (!isMaking && mayBegin) {
      if (asked == null && isLeftBehind) asked = glsl.replacements
      val replacements = asked
      if (replacements != null) {
        ofWork = replacements
        work.begin(() => glsl.change(replacements))
        takeMade()
      }
    }
  }

  override def close(): Unit = work.close()

  private def takeMade(): Unit = {
    val made = work.take()
    if (made != null) end(made)
  }

  private def end(result: ShaderChange | Throwable): Unit = {
    val isWanted = ofWork eq asked
    result match {
      case change: ShaderChange =>
        try {
          if (isWanted) {
            change.take()
            asked = null
            seenChanges = 0
          }
        } catch {
          case e: Exception => fail(e)
        } finally change.close()
      case why: Throwable => if (isWanted) fail(why)
    }
  }

  private def fail(why: Throwable): Unit = {
    asked = null
    whyNot = why
    if (seenChanges >= 0) seenChanges = device.lifetimes.changes
  }

  /** what another thread was making when the last change was made; costs nothing while nothing is made on the device */
  private def isLeftBehind: Boolean = seenChanges >= 0 && {
    val changes = device.lifetimes.changes
    changes != seenChanges && {
      seenChanges = changes
      glsl.isBehind
    }
  }
}

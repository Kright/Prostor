package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.vulkan.struct.GpuUntypedAddress
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq
import scala.reflect.ClassTag

/** An environment with all that it stands on, for who draws a frame: each of them gets here what it needs, so none has to pass it on.
 *
 * @param top whose GLSL the passes are compiled with, and whose `write` they read */
final class EnvironmentStack(val top: Environment) extends AutoCloseable {
  /** the lowest first, `top` last */
  val all: ArraySeq[Environment] = EnvironmentStack.upTo(top)
  private val opened = new CloseableScope

  /** the uppermost of a class, for a panel of it; null if there is none */
  def find[T <: Environment](using ClassTag[T]): T | Null = {
    all.reverseIterator.collectFirst { case found: T => found }.getOrElse(null)
  }

  /** Those that are made without a device, before shaders are compiled. If one refuses, those that were opened are closed. */
  def open(compiler: ShaderCompiler)(using VulkanDevice): Unit = this.closeOnFailure {
    for (case openable: OpenableEnvironment <- all) {
      openable.open(compiler, top)
      opened(openable)
    }
  }

  /** see [[Environment.expose]] */
  def expose(white: Double): Unit = {
    var i = 0
    while (i < all.length) {
      all(i).expose(white)
      i += 1
    }
  }

  /** see [[Environment.drawLit]] */
  def drawLit(list: VulkanCommandList, light: GpuUntypedAddress): Unit = {
    var i = 0
    while (i < all.length) {
      all(i).drawLit(list, light)
      i += 1
    }
  }

  /** see [[Environment.drawFar]] */
  def drawFar(list: VulkanCommandList, written: GpuUntypedAddress, origin: Pga3dPoint, groups: ArraySeq[ViewGroup], picture: HdrPicture): Unit = {
    var i = 0
    while (i < all.length) {
      all(i).drawFar(list, written, origin, groups, picture)
      i += 1
    }
  }

  /** those that it has opened, and no other; they may be opened again */
  override def close(): Unit = opened.close()
}


private object EnvironmentStack {
  private def upTo(top: Environment | Null): ArraySeq[Environment] = if (top == null) ArraySeq.empty else upTo(top.below) :+ top
}

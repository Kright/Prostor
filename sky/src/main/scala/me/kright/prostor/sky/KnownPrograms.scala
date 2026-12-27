package me.kright.prostor.sky

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Compute shaders whose tables are kept. It tells when a program of the caller has put another text in place of one: what the old one computed is no good then. */
private[sky] final class KnownPrograms(compiler: ShaderCompiler)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val all = ArrayBuffer[VulkanProgram]()
  /** beside each: what it was made of at the last call of [[areOther]] */
  private val known = ArrayBuffer[ArraySeq[VulkanSpirv]]()

  def program(shader: GlslPiece): VulkanProgram = {
    val made = scope.addOrCloseScope(new VulkanProgram(s"sky/${shader.name}", ArraySeq(shader.compile(compiler, VulkanShaderStage.Compute))))
    all += made
    known += made.stages
    made
  }

  /** whether the shaders are others than at the last call; allocates nothing */
  def areOther(): Boolean = {
    var isAny = false
    var i = 0
    while (i < all.length) {
      if (all(i).stages ne known(i)) {
        known(i) = all(i).stages
        isAny = true
      }
      i += 1
    }
    isAny
  }

  override def close(): Unit = scope.close()
}

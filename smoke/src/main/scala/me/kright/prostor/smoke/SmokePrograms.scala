package me.kright.prostor.smoke

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** what fills the tables
 *
 * @param below the functions of the environment without smoke
 * @param lamps the functions of lamps in the air */
private[smoke] final class SmokePrograms(compiler: ShaderCompiler, below: GlslPiece, lamps: GlslPiece)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val noise: VulkanProgram = program(SmokeGlsl.noiseTable)
  val density: VulkanProgram = program(SmokeGlsl.density)
  val ways: VulkanProgram = program(SmokeGlsl.ways)
  private val near = scope.addOrCloseScope(new SmokeLitPrograms(compiler, below, lamps, isFar = false))
  private var far: SmokeLitPrograms | Null = null

  /** those for far smoke are compiled when they are asked for first */
  def lit(isFar: Boolean): SmokeLitPrograms = {
    if (!isFar) return near
    val before = far
    if (before != null) return before

    val made = scope.addOrCloseScope(new SmokeLitPrograms(compiler, below, lamps, isFar = true))
    far = made
    made
  }

  override def close(): Unit = scope.close()

  private def program(shader: GlslPiece): VulkanProgram = scope.addOrCloseScope(SmokePrograms.compiled(compiler, shader))
}


private[smoke] object SmokePrograms {
  def compiled(compiler: ShaderCompiler, shader: GlslPiece)(using VulkanDevice): VulkanProgram =
    new VulkanProgram(s"smoke/${shader.name.stripPrefix("smoke_")}", ArraySeq(shader.compile(compiler, VulkanShaderStage.Compute)))
}

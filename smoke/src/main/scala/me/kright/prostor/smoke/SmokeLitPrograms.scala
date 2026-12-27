package me.kright.prostor.smoke

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.*

/** what gives smoke its light
 *
 * @param isFar whether the air before smoke and the shadows of clouds are on it. Two programs and no branch: with one the light of near smoke is other by its last bits */
private[smoke] final class SmokeLitPrograms(compiler: ShaderCompiler, below: GlslPiece, lamps: GlslPiece, isFar: Boolean)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val light: VulkanProgram = scope.addOrCloseScope(SmokePrograms.compiled(compiler, SmokeGlsl.light(below, lamps, isFar)))
  val columns: VulkanProgram = scope.addOrCloseScope(SmokePrograms.compiled(compiler, SmokeGlsl.columns(below, isFar)))

  override def close(): Unit = scope.close()
}

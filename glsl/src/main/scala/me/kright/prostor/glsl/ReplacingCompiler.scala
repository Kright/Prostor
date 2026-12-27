package me.kright.prostor.glsl

import me.kright.gametools.util.closeOnFailure
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanDevice, VulkanProgram, VulkanShaderStage, VulkanSpirv}

import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Puts texts of a program in place of pieces of GLSL: given to all that asks for a [[ShaderCompiler]], it reaches every shader and every variant
 * of one. Any thread. */
final class ReplacingCompiler(compiler: ShaderCompiler, first: ArraySeq[GlslReplacement]) extends ShaderCompiler {
  @volatile private var current = new GlslReplacements(first)
  private val met = ConcurrentHashMap.newKeySet[String]().nn
  /** of the stages that somebody still has */
  private val compiled = new WeakHashMap[VulkanSpirv, CompiledShader]()

  def replacements: ArraySeq[GlslReplacement] = current.all

  /** the names of all pieces of the shaders compiled by now */
  def names: ArraySeq[String] = met.toArray(new Array[String](0)).nn.map(_.nn).sorted.to(ArraySeq)

  /** those whose piece is in no shader compiled by now: the name is wrong, or what uses the piece is not made */
  def unused: ArraySeq[GlslReplacement] = replacements.filterNot(replacement => met.contains(replacement.name))

  /** a text that is not made of pieces, as it is */
  override def compile(stage: VulkanShaderStage, source: String, name: String): VulkanSpirv = compiler.compile(stage, source, name)

  def compile(shader: GlslPiece, stage: VulkanShaderStage): VulkanSpirv = {
    shader.pieces.foreach(piece => met.add(piece.name))
    compile(shader, stage, current)
  }

  /** All programs of the device that `replacements` would make otherwise are made with them, to be drawn with from [[ShaderChange.take]] on. On any thread,
   * while frames go on; it takes as long as making those programs did. What is wrong with a text is thrown, and nothing has changed. */
  def change(replacements: ArraySeq[GlslReplacement])(using VulkanDevice): ShaderChange = {
    val next = new GlslReplacements(replacements)
    val made = mutable.Map[VulkanSpirv, VulkanSpirv]()
    val change = new ShaderChange(() => current = next)
    change.closeOnFailure {
      for (program <- madeOtherwise(next)) {
        change.add(program, program.stages.map(stage => made.getOrElseUpdate(stage, {
          compiledBy(stage).filter(_.isOtherWith(next)).fold(stage)(known => compile(known.shader, known.stage, next))
        })))
      }
    }
    change
  }

  /** Whether a program has other texts than [[replacements]]: one that was in the making when a [[change]] looked for all there were. */
  def isBehind(using VulkanDevice): Boolean = madeOtherwise(current).nonEmpty

  private def compile(shader: GlslPiece, stage: VulkanShaderStage, by: GlslReplacements): VulkanSpirv = {
    val spirv = by.compile(compiler, shader, stage)
    compiled.synchronized(compiled.put(spirv, new CompiledShader(shader, stage, by.in(shader))))
    spirv
  }

  private def compiledBy(spirv: VulkanSpirv): Option[CompiledShader] = compiled.synchronized(Option(compiled.get(spirv)))

  private def madeOtherwise(by: GlslReplacements)(using device: VulkanDevice): ArraySeq[VulkanProgram] = device.lifetimes.live.collect {
    case program: VulkanProgram if program.stages.exists(compiledBy(_).exists(_.isOtherWith(by))) => program
  }
}

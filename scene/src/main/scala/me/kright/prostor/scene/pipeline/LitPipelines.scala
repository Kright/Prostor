package me.kright.prostor.scene.pipeline

import me.kright.prostor.scene.{MaterialCoverage, MaterialVariant}
import me.kright.prostor.scene.pipeline.LitPipelines.*
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** the pipelines of [[LitPrograms]], over the depth of all that is not blended
 *
 * @param solid of what is in that depth
 * @param over  of markings and of what is blended */
private[scene] final class LitPipelines(programs: LitPrograms, formats: VulkanTargetFormats, solid: VulkanPipelineState = inDepth, over: VulkanPipelineState = overlaid) {
  private val opaque = PipelineVariants.of(programs.opaque, solid, formats)
  private val thin = if (programs.thin eq programs.opaque) opaque else PipelineVariants.of(programs.thin, solid, formats)
  private val markings = PipelineVariants.of(programs.blended, over.copy(depthBias = biasOfMarkings), formats)
  private val blended = PipelineVariants.of(programs.blended, over, formats)

  private val overByChannel = over.copy(blend = VulkanBlend.PremultipliedByChannel)
  private val tinted = if (programs.tinted eq programs.blended) blended else PipelineVariants.of(programs.tinted, overByChannel, formats)
  private val blendedBacks = new WantedPipeline(programs.blended, over.copy(cull = VulkanCull.Front), formats)
  private val tintedBacks = if (programs.tinted eq programs.blended) blendedBacks else new WantedPipeline(programs.tinted, overByChannel.copy(cull = VulkanCull.Front), formats)

  def of(coverage: MaterialCoverage, variant: MaterialVariant): PipelineVariants = coverage match {
    case MaterialCoverage.Opaque | MaterialCoverage.CutOut => if (variant == MaterialVariant.Thin) thin else opaque
    case MaterialCoverage.Marking => markings
    case MaterialCoverage.Blended => if (variant == MaterialVariant.Tinted) tinted else blended
  }

  /** the far sides of what is blended, alone; not among [[all]] */
  def backs(variant: MaterialVariant): WantedPipeline = if (variant == MaterialVariant.Tinted) tintedBacks else blendedBacks

  def all: ArraySeq[WantedPipeline] = ArraySeq(opaque, thin, markings, blended, tinted).distinct.flatMap(_.all)
}


private[scene] object LitPipelines {
  private val inDepth: VulkanPipelineState = VulkanPipelineState(depthCompare = VulkanCompare.Equal, depthWrite = false)
  private val overlaid: VulkanPipelineState = VulkanPipelineState(depthWrite = false, blend = VulkanBlend.Premultiplied)
  /** A marking and what it lies on have triangles of their own and versions that are off by a pixel each. Measured, see DESIGN.md. */
  val biasOfMarkings: VulkanDepthBias = VulkanDepthBias(steps = 16, pixels = 2)
}

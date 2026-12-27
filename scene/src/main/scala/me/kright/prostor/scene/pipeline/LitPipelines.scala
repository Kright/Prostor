package me.kright.prostor.scene.pipeline

import me.kright.prostor.scene.MaterialCoverage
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

  def of(coverage: MaterialCoverage, isThin: Boolean): PipelineVariants = coverage match {
    case MaterialCoverage.Opaque | MaterialCoverage.CutOut => if (isThin) thin else opaque
    case MaterialCoverage.Marking => markings
    case MaterialCoverage.Blended => blended
  }

  def all: ArraySeq[WantedPipeline] = ArraySeq(opaque, thin, markings, blended).distinct.flatMap(_.all)
}


private[scene] object LitPipelines {
  private val inDepth: VulkanPipelineState = VulkanPipelineState(depthCompare = VulkanCompare.Equal, depthWrite = false)
  private val overlaid: VulkanPipelineState = VulkanPipelineState(depthWrite = false, blend = VulkanBlend.Premultiplied)
  /** A marking and what it lies on have triangles of their own and versions that are off by a pixel each. Measured, see DESIGN.md. */
  val biasOfMarkings: VulkanDepthBias = VulkanDepthBias(steps = 16, pixels = 2)

  /** the far sides of what is blended, alone */
  def backs(programs: LitPrograms, formats: VulkanTargetFormats): WantedPipeline =
    new WantedPipeline(programs.blended, overlaid.copy(cull = VulkanCull.Front), formats)
}

package me.kright.prostor.scene.question

import me.kright.prostor.scene.{DrawBucket, MaterialCoverage}
import me.kright.prostor.scene.pipeline.{LitPipelines, PipelineVariants, SideBySide, WantedPipeline, WantedProgram}
import me.kright.prostor.vulkan.*

/** The pipelines that draw materials of one type into a [[PickPicture]], made by the constructor. All that is drawn hides what is behind it, glass too. */
private[scene] final class PickPipelines(program: WantedProgram, compiling: SideBySide) {
  private val things = PipelineVariants.of(program, VulkanPipelineState(), PickPicture.formats)
  private val markings = {
    // as far as in the frame, whose pixels are larger
    val bias = LitPipelines.biasOfMarkings.copy(pixels = LitPipelines.biasOfMarkings.pixels * PickPicture.texelsOfPixel)
    PipelineVariants.of(program, VulkanPipelineState(depthBias = bias), PickPicture.formats)
  }
  WantedPipeline.makeAll(things.all ++ markings.all, compiling)

  def apply(bucket: DrawBucket): VulkanPipeline = {
    val made = if (bucket.coverage == MaterialCoverage.Marking) markings else things
    made(bucket.doubleSided, isSwitching = false)
  }
}

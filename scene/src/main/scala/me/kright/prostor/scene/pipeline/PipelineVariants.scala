package me.kright.prostor.scene.pipeline

import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** The pipelines of one kind of things: for one side, for two; then the same for objects in the middle of a switch. */
private[scene] final class PipelineVariants(val all: ArraySeq[WantedPipeline]) {
  def apply(doubleSided: Boolean, isSwitching: Boolean): VulkanPipeline = all((if (doubleSided) 1 else 0) + (if (isSwitching) 2 else 0)).made
}


private[scene] object PipelineVariants {
  /** with one sample a pixel nothing is in the middle of a switch */
  def of(programs: SwitchablePrograms, state: VulkanPipelineState, formats: VulkanTargetFormats): PipelineVariants = {
    val plain = of(programs.plain, state, formats)
    if (formats.samples == 1) plain else new PipelineVariants(plain.all ++ of(programs.switching, state, formats).all)
  }

  /** for what switches at once */
  def of(program: WantedProgram, state: VulkanPipelineState, formats: VulkanTargetFormats): PipelineVariants =
    new PipelineVariants(ArraySeq(VulkanCull.Back, VulkanCull.None).map(cull => new WantedPipeline(program, state.copy(cull = cull), formats)))
}

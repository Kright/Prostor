package me.kright.prostor.scene.question

import me.kright.prostor.scene.{SceneView, SceneViews}
import me.kright.prostor.scene.pipeline.{LitPipelines, LitPrograms, SideBySide, WantedPipeline}
import me.kright.prostor.vulkan.*

/** The pipelines that draw materials of one type into the numbers of any [[SceneView]], made by the constructor.
 *
 * @param formats of the picture whose depth they are drawn over */
private[scene] final class ViewPipelineSet(formats: VulkanTargetFormats, programs: LitPrograms, compiling: SideBySide) {
  private val nearest = of(solid = VulkanPipelineState(depthCompare = VulkanCompare.Equal, depthWrite = false), over = VulkanPipelineState(depthWrite = false))
  private val added = of(solid = VulkanPipelineState(depthCompare = VulkanCompare.Equal, depthWrite = false, blend = VulkanBlend.Add), over = VulkanPipelineState(depthWrite = false, blend = VulkanBlend.Add))
  private val allAdded = {
    val state = VulkanPipelineState(depthCompare = VulkanCompare.Always, depthWrite = false, blend = VulkanBlend.Add)
    of(solid = state, over = state)
  }
  WantedPipeline.makeAll(nearest.all ++ added.all ++ allAdded.all, compiling)

  def apply(view: SceneView): LitPipelines = view match {
    case SceneView.Overdraw | SceneView.Rays | SceneView.RayLight => added
    case SceneView.Layers => allAdded
    case _ => nearest
  }

  private def of(solid: VulkanPipelineState, over: VulkanPipelineState): LitPipelines =
    new LitPipelines(programs, SceneViews.formatsOver(formats), solid, over)
}

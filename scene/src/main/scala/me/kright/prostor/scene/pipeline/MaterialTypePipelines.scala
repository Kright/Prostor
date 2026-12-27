package me.kright.prostor.scene.pipeline

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{MaterialType, SceneLighting, SceneReflections}
import me.kright.prostor.scene.question.{PickPipelines, ViewPipelineSet}
import me.kright.prostor.vulkan.*

/** The shaders of one type of materials and its pipelines for all targets it was prepared for. */
private[scene] final class MaterialTypePipelines(val materialType: MaterialType[?], environment: GlslPiece, lighting: SceneLighting, reflections: SceneReflections,
                                                 compiler: ShaderCompiler, unmovedDepth: SwitchablePrograms, compiling: SideBySide)
                                                (using VulkanDevice) extends AutoCloseable {
  private val programs = new MaterialPrograms(materialType, environment, lighting, reflections, compiler, unmovedDepth)
  private val sets = new ByFormats(formats => new MaterialPipelineSet(materialType, formats, programs))
  private val viewSets = new ByFormats(formats => new ViewPipelineSet(formats, programs.viewed, compiling))

  /** nothing is made yet */
  def of(formats: VulkanTargetFormats): MaterialPipelineSet = sets.prepare(formats)

  def find(formats: VulkanTargetFormats): MaterialPipelineSet | Null = sets.find(formats)

  /** for the views of a scene over the depth of a picture of `formats` */
  def prepareViews(formats: VulkanTargetFormats): ViewPipelineSet = viewSets.prepare(formats)

  def findViews(formats: VulkanTargetFormats): ViewPipelineSet | Null = viewSets.find(formats)

  /** for a [[ScenePick]] */
  lazy val picked: PickPipelines = new PickPipelines(programs.picked, compiling)

  override def close(): Unit = programs.close()
}

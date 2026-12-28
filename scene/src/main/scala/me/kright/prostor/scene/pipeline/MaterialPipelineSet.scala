package me.kright.prostor.scene.pipeline

import me.kright.prostor.scene.{MaterialCoverage, MaterialType, MaterialVariant, SceneMirroring, given}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** All pipelines that may draw materials of one type into one kind of targets, made when they are [[wanted]].
 *
 * @param formats of the pass of colour; that of depth has the same without the colours. A map of shadows has none at all: there is depth
 *                alone, and what is nearer than its near side is pressed onto it */
private[scene] final class MaterialPipelineSet(materialType: MaterialType[?], formats: VulkanTargetFormats, programs: MaterialPrograms) {
  private val isOfShadows = formats.colors.isEmpty
  private val writesDepth = VulkanPipelineState(depthClamp = isOfShadows)
  private val depthFormats = formats.copy(colors = ArraySeq.empty)
  private val opaqueDepth = PipelineVariants.of(programs.depth, writesDepth, depthFormats)
  private val coverage = PipelineVariants.of(programs.coverage, writesDepth, depthFormats)
  private val lit = if (isOfShadows) null else new LitPipelines(programs.lit, formats)
  private val traced = if (isOfShadows || programs.traced == null) null else new LitPipelines(programs.traced, formats)

  def depth(coverage: MaterialCoverage, doubleSided: Boolean, isSwitching: Boolean): VulkanPipeline = {
    if (!coverage.isSolid) throw new IllegalArgumentException(s"$materialType: markings and blended things are not in the pass of depth")
    depthOf(coverage)(doubleSided, isSwitching)
  }

  /** @param isTraced of a type that is not it is no matter */
  def color(coverage: MaterialCoverage, doubleSided: Boolean, isSwitching: Boolean, isTraced: Boolean, variant: MaterialVariant): VulkanPipeline = {
    val pipelines = if (isTraced && traced != null) traced else lit.nn
    pipelines.of(coverage, variant)(doubleSided, isSwitching)
  }

  /** null where one call draws both sides */
  def backs(coverage: MaterialCoverage, doubleSided: Boolean, variant: MaterialVariant): VulkanPipeline | Null = {
    if (traced != null && doubleSided && coverage == MaterialCoverage.Blended) lit.nn.backs(variant).made else null
  }

  /** all that such things are drawn by, the dearest first */
  def wanted(kind: DrawKind, mirroring: Set[SceneMirroring]): ArraySeq[WantedPipeline] = {
    val hasBacks = traced != null && mirroring.contains(SceneMirroring.World) && kind.coverage == MaterialCoverage.Blended
    val ofBacks = if (hasBacks) ArraySeq(lit.nn.backs(kind.variant)) else ArraySeq.empty[WantedPipeline]
    val ofDepth = if (kind.coverage.isSolid) depthOf(kind.coverage).all else ArraySeq.empty[WantedPipeline]
    colorsOf(kind, mirroring).flatMap(_.all) ++ ofBacks ++ ofDepth
  }

  private def depthOf(coverage: MaterialCoverage): PipelineVariants = if (coverage == MaterialCoverage.CutOut) this.coverage else opaqueDepth

  private def colorsOf(kind: DrawKind, mirroring: Set[SceneMirroring]): ArraySeq[PipelineVariants] = {
    val byWorld = if (mirroring.contains(SceneMirroring.World)) traced else null
    val bySky = if (traced == null || mirroring.contains(SceneMirroring.Sky)) lit else null
    ArraySeq(byWorld, bySky).flatMap(pipelines => if (pipelines == null) None else Some(pipelines.of(kind.coverage, kind.variant)))
  }
}

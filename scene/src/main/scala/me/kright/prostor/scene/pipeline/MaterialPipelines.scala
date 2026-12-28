package me.kright.prostor.scene.pipeline

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{DrawBucket, MaterialType, SceneGlsl, SceneLighting, SceneMirroring, SceneReflections, SceneView, SkyReflections, given}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** The pipelines of all types of materials. Nothing is compiled while drawing, and nothing beforehand that is not asked for.
 *
 * @param environment the functions of an `Environment`
 * @param own         types beside [[MaterialType.standard]]
 * @param reflections of those that are traced, possible on this device
 * @param compiling   what helps the thread that calls [[prepare]] */
private[scene] final class MaterialPipelines(compiler: ShaderCompiler, environment: GlslPiece, lighting: SceneLighting, own: ArraySeq[MaterialType[?]] = ArraySeq.empty,
                                             reflections: SceneReflections = SkyReflections, compiling: SideBySide = new SideBySide(_.run(), mostHelpers = 0))
                             (using VulkanDevice) extends AutoCloseable {
  val types: ArraySeq[MaterialType[?]] = MaterialType.standard +: own
  for (sameName <- types.groupBy(_.name).values if sameName.size > 1) {
    throw new IllegalArgumentException(s"${sameName.size} types of materials are named '${sameName(0).name}'")
  }

  private val scope = new CloseableScope
  private val unmovedDepth = {
    def wanted(name: String, stages: => ArraySeq[VulkanSpirv]): WantedProgram =
      new WantedProgram(() => scope.synchronized(scope(new VulkanProgram(name, stages))))

    def vertex(isSwitching: Boolean): VulkanSpirv = SceneGlsl.depth(isSwitching).compile(compiler, VulkanShaderStage.Vertex)

    SwitchablePrograms(
      plain = wanted("materials/depth", ArraySeq(vertex(isSwitching = false))),
      switching = wanted("materials/depth/switching", ArraySeq(vertex(isSwitching = true), SceneGlsl.share.compile(compiler, VulkanShaderStage.Fragment))))
  }
  private val ofTypes = types.map(materialType => scope(new MaterialTypePipelines(materialType, environment, lighting, reflections, compiler, unmovedDepth, compiling)))

  /** Makes all pipelines of a type for a picture, or finds them, whatever state and sides a material of it may have: on any thread, for seconds where the driver has not seen them.
   *
   * @param formats of the pass of colour, `HdrPicture.formats`; without colours, of a map of shadows */
  def prepare(typeName: String, formats: VulkanTargetFormats): ArraySeq[VulkanPipeline] = {
    val everything = SceneMirroring.values.toSet
    val all = DrawKind.allOf(typeName).flatMap(wanted(_, formats, everything)).distinct
    WantedPipeline.makeAll(all, compiling)
    all.map(_.made)
  }

  /** what draws such things into these targets */
  private[scene] def wanted(kind: DrawKind, formats: VulkanTargetFormats, mirroring: Set[SceneMirroring]): ArraySeq[WantedPipeline] = of(kind.materialType).of(formats).wanted(kind, mirroring)

  /** For the pass of depth alone, of a picture of `formats`; blended things have none.
   *
   * @param isSwitching for objects in the middle of a switch, in a picture of more than one sample */
  def depth(bucket: DrawBucket, formats: VulkanTargetFormats, isSwitching: Boolean = false): VulkanPipeline = {
    prepared(bucket.materialType, formats).depth(bucket.coverage, bucket.doubleSided, isSwitching)
  }

  /** For the pass of colour, over the depth of all that is not blended.
   *
   * @param isSwitching as for [[depth]]; blended things switch at once
   * @param isTraced    whether what is traced mirrors by `reflections`, else the sky */
  def color(bucket: DrawBucket, formats: VulkanTargetFormats, isSwitching: Boolean = false, isTraced: Boolean = false): VulkanPipeline = {
    prepared(bucket.materialType, formats).color(bucket.coverage, bucket.doubleSided, isSwitching, isTraced, bucket.variant)
  }

  /** Of blended things that are traced and have two sides: behind a pane is a cabin or a room, so its back mirrors nothing, and a shader that could trace
   * is dear there. [[fronts]] draws the other side, after it; null for all others, which [[color]] draws whole. */
  def backs(bucket: DrawBucket, formats: VulkanTargetFormats): VulkanPipeline | Null =
    prepared(bucket.materialType, formats).backs(bucket.coverage, bucket.doubleSided, bucket.variant)

  def fronts(bucket: DrawBucket, formats: VulkanTargetFormats): VulkanPipeline =
    prepared(bucket.materialType, formats).color(bucket.coverage, doubleSided = false, isSwitching = false, isTraced = true, bucket.variant)

  /** [[prepare]] for the numbers of any [[SceneView]] over the depth of such a picture */
  def prepareViews(typeName: String, formats: VulkanTargetFormats): Unit = {
    val _ = of(typeName).prepareViews(formats)
  }

  /** [[color]] for the numbers of a view; both sides of what is blended at once */
  def viewed(bucket: DrawBucket, formats: VulkanTargetFormats, isSwitching: Boolean, view: SceneView): VulkanPipeline = {
    val found = of(bucket.materialType).findViews(formats)
    if (found == null) throw new IllegalStateException(s"no pipelines draw views of the material type '${bucket.materialType}' over $formats: `prepareViews` makes them")
    found(view).of(bucket.coverage, bucket.variant)(bucket.doubleSided, isSwitching)
  }

  /** for every [[ScenePick]] */
  def preparePicks(typeName: String): Unit = {
    val _ = of(typeName).picked
  }

  /** for a [[ScenePick]]; made here if [[preparePicks]] was not called */
  def picked(bucket: DrawBucket): VulkanPipeline = of(bucket.materialType).picked(bucket)

  override def close(): Unit = scope.close()

  private def prepared(typeName: String, formats: VulkanTargetFormats): MaterialPipelineSet = {
    val found = of(typeName).find(formats)
    if (found == null) {
      throw new IllegalStateException(s"no pipelines draw the material type '$typeName' into $formats: `prepare` makes them before the first frame that needs them")
    }
    found
  }

  private def of(typeName: String): MaterialTypePipelines = {
    var i = 0
    while (i < ofTypes.length) {
      if (ofTypes(i).materialType.name == typeName) return ofTypes(i)
      i += 1
    }
    throw new IllegalArgumentException(s"no type of materials is named '$typeName', there are ${types.map(_.name).mkString(", ")}")
  }
}

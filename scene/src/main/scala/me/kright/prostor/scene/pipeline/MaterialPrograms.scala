package me.kright.prostor.scene.pipeline

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.{MaterialType, PlainLighting, SceneGlsl, SceneLighting, SceneReflections, SkyReflections, given}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** The shaders of a [[MaterialType]], each compiled when it is first asked for.
 *
 * @param unmovedDepth of opaque things whose type does not move them, all types have it in common */
private[scene] final class MaterialPrograms(materialType: MaterialType[?], environment: GlslPiece, lighting: SceneLighting, reflections: SceneReflections, compiler: ShaderCompiler,
                                            unmovedDepth: SwitchablePrograms)
                                           (using device: VulkanDevice) extends AutoCloseable {
  /** gets programs from several threads, under its lock */
  private val scope = new CloseableScope

  /** of opaque things */
  val depth: SwitchablePrograms = {
    if (!materialType.isMoving) unmovedDepth
    else SwitchablePrograms(
      plain = wanted("depth", surfaceVertex(PlainLighting, isSwitching = false), fragment = null),
      switching = wanted("depth/switching", surfaceVertex(PlainLighting, isSwitching = true), SceneGlsl.shareOfSurface))
  }
  val coverage: SwitchablePrograms = switchable("coverage", surfaceVertex(PlainLighting, _))(SceneGlsl.coverage(materialType.surface, _))
  /** by [[SkyReflections]] */
  val lit: LitPrograms = litBy(SkyReflections, "")
  /** by those of the scene; null for a type that mirrors the sky alone */
  val traced: LitPrograms | Null = if (materialType.isTraced && (reflections ne SkyReflections)) litBy(reflections, "/traced") else null

  /** for a [[SceneView]] */
  val viewed: LitPrograms = {
    val hasBarycentrics = device.has(VulkanFeature.Barycentrics)
    val rays = SceneGlsl.raysViewed(environment, lighting, if (materialType.isTraced) reflections else SkyReflections)
    val solid = switchable("view", viewedVertex)(SceneGlsl.view(materialType.surface, lighting, rays, hasBarycentrics, _))
    val over = wanted("view/over", viewedVertex(isSwitching = false), SceneGlsl.viewOver(materialType.surface, lighting, rays, hasBarycentrics))
    LitPrograms(opaque = solid, thin = solid, blended = over, tinted = over)
  }

  /** for a [[ScenePick]] */
  val picked: WantedProgram = wanted("pick", viewedVertex(isSwitching = false), SceneGlsl.pick(materialType.surface))

  override def close(): Unit = scope.close()

  private def litBy(reflections: SceneReflections, suffix: String): LitPrograms = {
    // the light of lenses is read here, which the depth is drawn without
    val vertex = surfaceVertex(lighting, _)
    val lit = SceneGlsl.lit(environment, lighting, reflections)
    val blended = wanted(s"blended$suffix", vertex(false), SceneGlsl.blended(materialType.surface, lit))
    LitPrograms(
      opaque = switchable(s"opaque$suffix", vertex)(SceneGlsl.opaque(environment, materialType.surface, lit, _, isThin = false)),
      thin = switchable(s"thin$suffix", vertex)(SceneGlsl.opaque(environment, materialType.surface, lit, _, isThin = true)),
      blended = blended,
      tinted = if (device.has(VulkanFeature.DualSourceBlend)) wanted(s"tinted$suffix", vertex(false), SceneGlsl.tinted(materialType.surface, lit)) else blended)
  }

  private def surfaceVertex(lighting: SceneLighting, isSwitching: Boolean): GlslPiece = SceneGlsl.surfaceVertex(materialType.movedPlace, lighting.lensGlsl, isSwitching)

  private def viewedVertex(isSwitching: Boolean): GlslPiece = SceneGlsl.viewedVertex(materialType.movedPlace, isSwitching)

  /** @param vertex gets whether it is for a switch, and so does `fragment` */
  private def switchable(name: String, vertex: Boolean => GlslPiece)(fragment: Boolean => GlslPiece): SwitchablePrograms = SwitchablePrograms(
    plain = wanted(name, vertex(false), fragment(false)),
    switching = wanted(s"$name/switching", vertex(true), fragment(true)))

  private def wanted(name: String, vertex: GlslPiece, fragment: GlslPiece | Null): WantedProgram = new WantedProgram(() => {
    val ofPixels = if (fragment == null) None else Some(compiled(fragment, VulkanShaderStage.Fragment))
    val made = new VulkanProgram(s"materials/${materialType.name}/$name", compiled(vertex, VulkanShaderStage.Vertex) +: ofPixels.to(ArraySeq))
    scope.synchronized(scope(made))
  })

  private def compiled(shader: GlslPiece, stage: VulkanShaderStage): VulkanSpirv = {
    try shader.compile(compiler, stage) catch {
      case e: IllegalArgumentException => throw new IllegalArgumentException(s"$materialType: ${e.getMessage}", e)
    }
  }
}

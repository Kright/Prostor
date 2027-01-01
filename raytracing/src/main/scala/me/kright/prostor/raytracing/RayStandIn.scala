package me.kright.prostor.raytracing

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.{ColorStream, LinearColor, Material, MaterialSlot, SurfaceStream}
import me.kright.prostor.scene.{MaterialType, SceneGlsl}

import scala.collection.immutable.ArraySeq

/** The material of a coarse mesh that rays meet in place of what a shader moves, `scene.seenIn(node, ViewKind.Ray)`. It may lie lower than that, which then throws its shadow over it: so each vertex says how
 * far up the light is to be asked for. Its look is that of its vertices, written by [[write]]; the mesh has colours and no maps. */
object RayStandIn {
  val name = "ray stand-in"

  def material(name: String): Material = Material(name, roughness = 1, specular = 0, slot = MaterialSlot(RayStandIn.name, Map.empty, Map.empty))

  /** @param up  metres to what it stands for
   *  @param sky 0 to 1, the share of the light of the sky that gets there */
  def write(surface: SurfaceStream, colors: ColorStream, vertex: Int, color: LinearColor, up: Double, sky: Double): Unit = {
    val most = Math.max(Math.max(color.r, color.g), Math.max(color.b, 1e-6))
    colors.set(vertex, LinearColor(color.r / most, color.g / most, color.b / most), alpha = Math.sqrt(most))
    surface.setUv(vertex, up, sky)
  }

  private[raytracing] val glsl: GlslPiece = new GlslPiece("ray_stand_in", ArraySeq.empty, GlslPiece.resource(getClass, "ray_stand_in.glsl"), SceneGlsl.surface)

  private[raytracing] val materialType: MaterialType[?] = MaterialType[NoParameters](name,
    "Surface surface(SurfacePoint at, MaterialRow row, NoParameters own) { return standInSurface(at, row); }", uses = ArraySeq(glsl))((_, _) => NoParameters())
}

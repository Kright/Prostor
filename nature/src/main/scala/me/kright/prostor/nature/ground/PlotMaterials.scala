package me.kright.prostor.nature.ground

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.{Material, MaterialSlot, MaterialState}
import me.kright.prostor.nature.{GroundPaint, NatureGlsl, Plot}
import me.kright.prostor.scene.{MaterialType, VertexMovement}
import me.kright.prostor.vulkan.struct.GpuHandle

import scala.collection.immutable.ArraySeq

/** The ground at the border of a [[Plot]]: patches that end there, and the [[PlotRim]] between them and what the program draws. Their pictures are those of the [[Ground]]. */
private[nature] object PlotMaterials {
  /** a patch of the ground with a hole */
  val cutType: MaterialType[GroundPaint] = typeOf("ground_cut",
    """Surface surface(SurfacePoint at, MaterialRow row, GroundPaint own) {
      |  Surface s = groundSurface(at, row, own);
      |  s.alpha = plotAlpha(own.view, vec2(at.origin.xz) + at.place.xz);
      |  return s;
      |}""".stripMargin, GroundMaterial.movement)

  /** The rim lies where the windows say, up to `reach` from where its mesh does. */
  val rimType: MaterialType[GroundPaint] = typeOf("ground_rim", "Surface surface(SurfacePoint at, MaterialRow row, GroundPaint own) { return groundSurface(at, row, own); }",
    VertexMovement(PlotRim.glsl + GlslPiece.resource(NatureGlsl.getClass, "rim_moved.glsl"), reach = PlotRim.reach, movesShadow = false))

  val cut: Material = Material("ground", state = MaterialState.CutOut(0.5), roughness = 0.95, diffuseRoughness = GroundPaint.rough, slot = MaterialSlot("ground_cut", Map.empty, Map.empty))
  val rim: Material = Material("rim", roughness = 0.95, diffuseRoughness = GroundPaint.rough, slot = MaterialSlot("ground_rim", Map.empty, Map.empty))

  private def typeOf(name: String, surface: String, movement: VertexMovement): MaterialType[GroundPaint] =
    MaterialType(name, surface, movement, uses = ArraySeq(NatureGlsl.ground), surfaceUses = ArraySeq(NatureGlsl.paint))((_, _) => GroundPaint.of(_ => GpuHandle(0)))
}

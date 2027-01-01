package me.kright.prostor.scene

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.MaterialSlot
import me.kright.prostor.scene.gpu.{MaterialTable, RecordChangesPush}
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture}

import scala.collection.immutable.ArraySeq

/** What a kind of materials makes of a surface, as functions of GLSL; the engine computes the light and makes all variants for the passes.
 * [[MaterialType.standard]] draws a `Material` as it is, others are found by the name of its `slot`.
 *
 * @param surface    has `Surface surfaceOf(SurfacePoint, MaterialRow)`. **A ray does not see it**: it sees the fields of the `Material` that has the slot, its colour, maps and roughness, so let them be near
 * @param movedPlace has `vec3 movedPlace(inout VertexPoint, MaterialRow)`
 * @param reach      metres a vertex moves at most
 * @param movesShadow see [[VertexMovement]], and there `givesHeight`
 * @param isTraced   it mirrors what the [[SceneReflections]] of its scene see. How others see it by a ray is no matter of this: `surface`
 * @param parameters null for the standard type */
final class MaterialType[P](val name: String, val surface: GlslPiece, val movedPlace: GlslPiece, val reach: Double, val movesShadow: Boolean, val givesHeight: Boolean,
                            val isTraced: Boolean, val parameters: MaterialParameters[P] | Null) {
  def isMoving: Boolean = reach > 0

  override def toString: String = s"material type '$name'"
}


object MaterialType {
  /** @param surface    `Surface surface(SurfacePoint at, MaterialRow row, P own)` and what it needs, over [[SceneGlsl.surface]]. **A ray does not see it**, but the fields of the `Material`:
   *                    a colour that is only here is missing in reflections by rays
   *  @param uses       pieces that both texts stand on
   *  @param isTraced   it mirrors the world and not only the sky, where the scene has rays
   *  @param surfaceUses pieces of `surface` alone: with `dFdx` in them, which no vertex has
   *  @param parameters see [[MaterialParameters.of]] */
  inline def apply[P](name: String, surface: String, movement: VertexMovement | Null = null, uses: ArraySeq[GlslPiece] = ArraySeq.empty,
                      isTraced: Boolean = false, surfaceUses: ArraySeq[GlslPiece] = ArraySeq.empty)
                     (parameters: (MaterialSlot, String => GpuTexture) => P)
                     (using struct: GpuStruct[P]): MaterialType[P] = {
    val changesPush: GpuStruct[RecordChangesPush[P]] = GpuStruct.derived
    of(name, surface, movement, uses, isTraced, surfaceUses, new MaterialParameters[P](struct, changesPush, parameters, (value, to) => GpuStruct.write[P](value, to, offset = 0)))
  }

  def of[P](name: String, surface: String, movement: VertexMovement | Null, uses: ArraySeq[GlslPiece], isTraced: Boolean, surfaceUses: ArraySeq[GlslPiece], parameters: MaterialParameters[P]): MaterialType[P] = {
    val struct = parameters.struct
    val own = new GlslPiece(s"$name, own", ArraySeq(struct),
      s"layout(buffer_reference, std430, buffer_reference_align = ${struct.kind.align}) readonly buffer OwnAt { ${struct.kind.glsl} at[]; };\n",
      SceneGlsl.push)
    val surfaceText = new GlslPiece(name, ArraySeq.empty, surface, (SceneGlsl.surface +: own +: (uses ++ surfaceUses))*)
    val surfaceOf = new GlslPiece(s"after $name", ArraySeq.empty,
      "Surface surfaceOf(SurfacePoint at, MaterialRow row) { return surface(at, row, OwnAt(push.own).at[row.own]); }", surfaceText)
    val movedPlace = if (movement == null) SceneGlsl.unmoved
      else {
        val movedText = new GlslPiece(s"$name, moved", ArraySeq.empty, movement.glsl, (SceneGlsl.vertexPoint +: own +: uses)*)
        new GlslPiece(s"after $name, moved", ArraySeq.empty,
          "vec3 movedPlace(inout VertexPoint at, MaterialRow row) { return moved(at, OwnAt(push.own).at[row.own]); }", movedText)
      }
    new MaterialType(name, surfaceOf, movedPlace, reach = if (movement == null) 0 else movement.reach,
      movesShadow = movement != null && movement.movesShadow, givesHeight = movement != null && movement.givesHeight, isTraced, parameters)
  }

  val standard: MaterialType[Nothing] = new MaterialType(MaterialTable.standard,
    new GlslPiece("standard", ArraySeq.empty,
      """// gives: Surface surfaceOf(SurfacePoint at, MaterialRow row)
        |// takes: surface
        |Surface surfaceOf(SurfacePoint at, MaterialRow row) { return standardSurface(at, row); }
        |""".stripMargin, SceneGlsl.surface),
    SceneGlsl.unmoved, reach = 0, movesShadow = false, givesHeight = false, isTraced = false, parameters = null)
}

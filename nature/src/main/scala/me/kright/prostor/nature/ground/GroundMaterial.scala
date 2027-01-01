package me.kright.prostor.nature.ground

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.*
import me.kright.prostor.nature.{GroundPaint, GroundPictures, NatureGlsl}
import me.kright.prostor.scene.{MaterialType, VertexMovement}

import scala.collection.immutable.ArraySeq

/** how the patches of the ground are drawn */
private[nature] object GroundMaterial {
  // The sphere of a patch has room for its heights already. The same text for a patch with a hole: written otherwise, a corner that two share was a bit off, a crack
  val movement: VertexMovement = VertexMovement(GlslPiece.resource(NatureGlsl.getClass, "ground_moved.glsl"), reach = 0.01, movesShadow = false, givesHeight = true)

  val materialType: MaterialType[GroundPaint] =
    MaterialType("ground", "Surface surface(SurfacePoint at, MaterialRow row, GroundPaint own) { return groundSurface(at, row, own); }", movement,
      uses = ArraySeq(NatureGlsl.ground), surfaceUses = ArraySeq(NatureGlsl.paint))((_, maps) => GroundPaint.of(maps))

  def of(pictures: GroundPictures): Material = {
    val maps = Map("turf" -> pictures.turf, "soil" -> pictures.soil, "rock" -> pictures.rock, "sand" -> pictures.sand, "noise" -> pictures.noise)
    Material("ground", roughness = 0.95, diffuseRoughness = GroundPaint.rough, slot = MaterialSlot("ground", Map.empty, maps.map((name, picture) => name -> SlotMap(picture, MapRole.Data))))
  }
}

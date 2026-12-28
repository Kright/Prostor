package me.kright.prostor.nature.ground

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.*
import me.kright.prostor.nature.{GroundPictures, NatureGlsl, RoadLine}
import me.kright.prostor.scene.{MaterialType, VertexMovement}

import scala.collection.immutable.ArraySeq

/** how the patches of the ground are drawn */
private[nature] object GroundMaterial {
  /** a vertex finds its height in the windows; the sphere of a patch has room for that already */
  private val movement = VertexMovement(text("ground_moved.glsl"), reach = 0.01, movesShadow = false, givesHeight = true)

  private def paints: String =
    s"""const int roadRuts = ${RoadPaint.Ruts.code};
       |const int roadAsphalt = ${RoadPaint.Asphalt.code};
       |const int roadLined = ${RoadPaint.LinedAsphalt.code};
       |const float roadRut = ${RoadLine.rut};
       |""".stripMargin

  val materialType: MaterialType[GroundOwn] =
    MaterialType("ground", paints + text("ground_surface.glsl"), movement, uses = ArraySeq(NatureGlsl.ground, NatureGlsl.kinds, NatureGlsl.pictures, NatureGlsl.asphalt))((_, maps) => GroundOwn.of(maps))

  def of(pictures: GroundPictures): Material = {
    val maps = Map("turf" -> pictures.turf, "soil" -> pictures.soil, "rock" -> pictures.rock, "sand" -> pictures.sand, "noise" -> pictures.noise)
    Material("ground", roughness = 0.95, diffuseRoughness = 0.9, slot = MaterialSlot("ground", Map.empty, maps.map((name, picture) => name -> SlotMap(picture, MapRole.Data))))
  }

  private def text(file: String): String = GlslPiece.resource(NatureGlsl.getClass, file)
}

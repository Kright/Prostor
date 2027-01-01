package me.kright.prostor.scenery.streets

import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.*
import me.kright.prostor.nature.{Noise, NatureGlsl, Wind}
import me.kright.prostor.region.{GroundCover, Rail}
import me.kright.prostor.region.surface.DrySummer
import me.kright.prostor.scene.{LevelMirror, MaterialType}
import me.kright.prostor.scenery.GlslConstants
import me.kright.prostor.view.ViewGlsl
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuTexture}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** Of the ground, of its water, and of lines on it. */
object StreetMaterials {
  private val groundName = "city ground"
  private val waterName = "city water"

  val groundType: MaterialType[GroundOwn] =
    MaterialType(groundName, covers + GlslPiece.resource(getClass, "ground_surface.glsl"))((slot, maps) => GroundOwn(maps("noise"), slot.numbers("dryness").toFloat))

  val waterType: MaterialType[RiverOwn] =
    MaterialType(waterName, waves + s"const float mirrorFadesFrom = ${RiverLife.fadesFrom}, mirrorHighest = ${RiverLife.highest};\n" + GlslPiece.resource(getClass, "water_surface.glsl"), uses = ArraySeq(NatureGlsl.wind, LevelMirror.glsl, ViewGlsl.brdf)) { (slot, maps) =>
      RiverOwn(GpuAddress(slot.numbers("wind").toLong), GpuAddress(slot.numbers("level").toLong), maps("noise"), slot.numbers("moves").toFloat)
    }

  private val farName = "city far ground"
  val farType: MaterialType[FarOwn] =
    MaterialType(farName, waves + GlslPiece.resource(getClass, "far_surface.glsl"))((_, maps) => FarOwn(maps("picture"), maps("noise")))

  /** its own colour, linear; it is dark and green, what one sees is the sky in it */
  val river: LinearColor = LinearColor(0.016, 0.024, 0.018)

  val types: ArraySeq[MaterialType[?]] = ArraySeq(groundType, waterType, farType)

  /** one image for all cells: it is on the card once */
  private val noise: Texture = {
    given Arena = Arena.global.nn
    Noise.texture
  }

  /** what a ray sees of it is a mean street
   *
   * @param dryness of [[DrySummer]] */
  def ground(dryness: Double): Material = Material("city ground", baseColor = LinearColor.white, roughness = 0.9, diffuseRoughness = 0.8,
    slot = MaterialSlot(groundName, Map("dryness" -> dryness), Map("noise" -> SlotMap(noise, MapRole.Data))))

  /** @param picture of the ground from above, its alpha 1 where it is dry
   * @param light   of lamps, cd/m², and where they are, null for nowhere */
  def far(picture: Texture, light: LinearColor, lamps: Texture | Null): Material = Material(farName, baseColor = river, roughness = 0.9, emission = if (lamps == null) LinearColor.black else light, emissionMap = lamps, slot = MaterialSlot(farName, Map.empty, Map("picture" -> SlotMap(picture, MapRole.Color), "noise" -> SlotMap(noise, MapRole.Data))))

  /** without waves or a mirror until [[RiverLife]] tells its models where the wind is and the level mirror */
  val stillWater: Material = Material("city water", baseColor = river, roughness = 0.1,
    slot = MaterialSlot(waterName, Map("wind" -> 0.0, "level" -> 0.0, "moves" -> 0.0), Map("noise" -> SlotMap(noise, MapRole.Data))))

  /** lines on a street */
  val paint: Material = Material("city paint", MaterialState.Marking(2), baseColor = LinearColor(0.5, 0.5, 0.5), roughness = 0.75, diffuseRoughness = 0.8, slot = ground(dryness = 0).slot)
  /** rails, which lie over the paint */
  val rails: Material = Material("city rails", MaterialState.Marking(3), baseColor = GroundCover.Rail.color, roughness = 0.4, slot = paint.slot)

  private def covers: String = {
    s"${GlslConstants.ordinals("cover", GroundCover.values)}${GlslConstants.colors("groundColors", GroundCover.values.map(_.color))}$dryTints${GlslConstants.colors("cropColors", GroundPattern.crops)}${GlslConstants.colors("yardColors", GroundPattern.yards)}" +
      GlslConstants.colors("earthColors", Array(GroundPattern.darkEarth, GroundPattern.lightEarth, GroundPattern.weeds)) + GlslConstants.colors("rockColors", GroundPattern.rocks)
  }

  /** what becomes of a colour by its light, and by which share */
  private def dryTints: String =
    s"const vec4 dryTints[${GroundCover.values.length}] = vec4[](${GroundCover.values.map(DrySummer.tint).map((color, share) => s"vec4(${color.r}, ${color.g}, ${color.b}, $share)").mkString(", ")});\n"

  /** metres of a train of waves, metres a second, slope */
  private def waves: String =
    """const float riverSizes[4] = float[](23.0, 7.7, 2.9, 1.1);
      |const float riverPaces[4] = float[](0.9, 0.6, 0.42, 0.3);
      |const float riverSlopes[4] = float[](0.05, 0.11, 0.17, 0.20);
      |""".stripMargin + GlslPiece.resource(getClass, "river_waves.glsl")
}

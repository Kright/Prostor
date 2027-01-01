package me.kright.prostor.scenery.houses

import me.kright.prostor.model.{LinearColor, Material, MaterialSlot}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.scenery.{GlslConstants, HouseStyle, RoofStuff, WallStuff}
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

import scala.collection.immutable.ArraySeq

/** All of a house by one shader: windows with rooms behind them, joints, tiles, by the [[HouseCode]] of its faces. The uv of a wall are bays along it and metres over the foot, of a roof metres along the eaves and up.
 *
 * What is finer than a pixel is not drawn but counted: a pattern is the share of the pixel that it covers, so a wall far away has its mean colour and nothing flickers. */
object HouseMaterial {
  private def glsl: String = ArraySeq(HouseStyle.glsl, FloorKind.glsl, HouseCode.glsl, GlslConstants.ordinals("style", HouseStyle.values), GlslConstants.ordinals("wall", WallStuff.values),
    GlslConstants.ordinals("roof", RoofStuff.values), GlslConstants.ordinals("foot", FloorKind.values),
    s"const int firstRoof = ${HouseCode.roofs};",
    s"const float leastStorey = ${HouseCode.leastStorey.toFloat}, gableFrom = ${HouseMaker.gableFrom.toFloat}, gableRise = ${(HouseMaker.gableStep / HouseCode.storeyStep).toFloat};",
    GlslPiece.resource(getClass, "house_surface.glsl")).mkString("\n")

  /** dark until [[HouseLamps]] tells it of its light */
  val materialType: MaterialType[HouseShown] =
    MaterialType("city houses", glsl, uses = ArraySeq(new GlslPiece("house_light", ArraySeq(GpuStruct[HouseLight]), "// gives: struct HouseLight")))((slot, _) => HouseShown(GpuAddress(0), isShining = 0, frame = slot.numbers.getOrElse("frame", 0.0).toInt))

  /** a ray sees this alone */
  val material: Material = material(HouseCodeFrame.World)

  def material(frame: HouseCodeFrame): Material = Material("houses", baseColor = LinearColor(0.35, 0.32, 0.28), roughness = 0.9, diffuseRoughness = 0.5, emission = LinearColor(1, 1, 1),
    slot = MaterialSlot("city houses", numbers = if (frame == HouseCodeFrame.World) Map.empty else Map("frame" -> frame.ordinal), maps = Map.empty))
}

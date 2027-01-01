package me.kright.prostor.nature

import me.kright.prostor.model.LinearColor
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuTexture}

/** What the ground is painted with, a [[GroundLook]] and its pictures on the card: what a shader needs for [[NatureGlsl.paint]].
 *
 * @param diffuseRoughness of 255, as in a `MaterialRow`: divided on the card as there, or the light is a bit another one */
final case class GroundPaint(grass: LinearColor, turfMap: GpuTexture,
                             dryGrass: LinearColor, soilMap: GpuTexture,
                             litter: LinearColor, rockMap: GpuTexture,
                             heath: LinearColor, sandMap: GpuTexture,
                             rock: LinearColor, noise: GpuTexture,
                             sand: LinearColor, rockUnder: Float,
                             snow: LinearColor, sandTo: Float,
                             dirt: LinearColor, heathFrom: Float,
                             asphalt: LinearColor, snowFrom: Float,
                             view: GpuAddress[GroundView], isPlain: Int = 0, diffuseRoughness: Int = Math.round(255 * GroundPaint.rough).toInt) derives GpuStruct {
  private[nature] def of(look: GroundLook, limits: GroundLimits, view: GpuAddress[GroundView]): GroundPaint = copy(
    grass = look.grass, dryGrass = look.dryGrass, litter = look.litter, heath = look.heath, rock = look.rock, sand = look.sand, snow = look.snow, dirt = look.dirt, asphalt = look.asphalt,
    rockUnder = limits.rockUnder.toFloat, sandTo = limits.sandTo.toFloat, heathFrom = limits.heathFrom.toFloat, snowFrom = limits.snowFrom.toFloat, view = view, isPlain = if (look.isPlain) 1 else 0)
}


private[nature] object GroundPaint {
  /** [[me.kright.prostor.model.Material.diffuseRoughness]] of all of it */
  inline val rough = 0.9

  /** before the look and the windows are known */
  def of(maps: String => GpuTexture): GroundPaint = {
    val none = LinearColor.black
    GroundPaint(none, maps("turf"), none, maps("soil"), none, maps("rock"), none, maps("sand"), none, maps("noise"), none, 0, none, 0, none, 0, none, 0, GpuAddress(0))
  }
}

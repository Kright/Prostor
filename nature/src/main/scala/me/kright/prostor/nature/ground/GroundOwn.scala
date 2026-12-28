package me.kright.prostor.nature.ground

import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.{GroundLimits, GroundLook, GroundView}
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuTexture, Pad}

/** the parameters of the material of the ground */
private[nature] final case class GroundOwn(grass: LinearColor, turfMap: GpuTexture,
                                           dryGrass: LinearColor, soilMap: GpuTexture,
                                           litter: LinearColor, rockMap: GpuTexture,
                                           heath: LinearColor, sandMap: GpuTexture,
                                           rock: LinearColor, noise: GpuTexture,
                                           sand: LinearColor, rockUnder: Float,
                                           snow: LinearColor, sandTo: Float,
                                           dirt: LinearColor, heathFrom: Float,
                                           asphalt: LinearColor, snowFrom: Float,
                                           view: GpuAddress[GroundView], isPlain: Int = 0, pad: Pad[4] = Pad()) derives GpuStruct {
  def of(look: GroundLook, limits: GroundLimits, view: GpuAddress[GroundView]): GroundOwn = copy(
    grass = look.grass, dryGrass = look.dryGrass, litter = look.litter, heath = look.heath, rock = look.rock, sand = look.sand, snow = look.snow, dirt = look.dirt, asphalt = look.asphalt,
    rockUnder = limits.rockUnder.toFloat, sandTo = limits.sandTo.toFloat, heathFrom = limits.heathFrom.toFloat, snowFrom = limits.snowFrom.toFloat, view = view, isPlain = if (look.isPlain) 1 else 0)
}


private[nature] object GroundOwn {
  /** before the look and the windows are known */
  def of(maps: String => GpuTexture): GroundOwn = {
    val none = LinearColor.black
    GroundOwn(none, maps("turf"), none, maps("soil"), none, maps("rock"), none, maps("sand"), none, maps("noise"), none, 0, none, 0, none, 0, none, 0, GpuAddress(0))
  }
}

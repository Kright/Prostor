package me.kright.prostor.scenery.streets

import me.kright.prostor.nature.WindView
import me.kright.prostor.scene.mirror.LevelView
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuTexture}

/** of the material of water
 *
 * @param moves 0 for a still one, which knows no wind and mirrors the sky alone: then the addresses are none */
private[streets] final case class RiverOwn(wind: GpuAddress[WindView], level: GpuAddress[LevelView], noise: GpuTexture, moves: Float) derives GpuStruct

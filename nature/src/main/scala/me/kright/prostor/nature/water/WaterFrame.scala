package me.kright.prostor.nature.water

import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.{GroundView, WindView}
import me.kright.prostor.scene.mirror.LevelView
import me.kright.prostor.vulkan.struct.{FixedArray, GpuAddress, GpuStruct, Pad}

/** What all water reads, written once a frame.
 *
 * @param swash   metres over the still water where its mesh lies: so high it runs up a beach
 * @param anchorX metres, from where phases of `waves` count
 * @param slopes  see [[WaterWaves]], of which there are `waveCount` */
private[nature] final case class WaterFrame(deep: LinearColor, clear: Float,
                                            shallow: LinearColor, foam: Float,
                                            sand: LinearColor, swash: Float,
                                            anchorX: Int, anchorZ: Int, slopes: Float, ripples: Float,
                                            ground: GpuAddress[GroundView], wind: GpuAddress[WindView], level: GpuAddress[LevelView],
                                            waves: FixedArray[Float, 168], waveCount: Int, pad: Pad[4] = Pad()) derives GpuStruct

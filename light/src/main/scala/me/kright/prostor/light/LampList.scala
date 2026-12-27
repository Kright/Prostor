package me.kright.prostor.light

import me.kright.prostor.light.lamp.LampGridRow
import me.kright.prostor.light.shadow.{BoxRow, LampMapRow}
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuUntypedAddress, IVec3, Pad}

/** see [[FrameLamps]]
 *
 * @param origin   of the frame
 * @param still    the grid of lamps that stand, anything if it has none
 * @param moving   and of those that move
 * @param sun      a [[SunRow]]
 * @param sunLight the number of the directional light that casts by it, -1 if there is none, and `sun` is anything then
 * @param grids    1 if there are lamps that stand, and 2 more if there are lamps that move
 * @param mapped   how many of the first lamps have two rows each in `maps`, which is anything if it is 0
 * @param nextInLens by the number of a lamp that of the next one with the same lens, -1 after the last; anything if `areLensesShared` is 0
 * @param boxes    those that these lamps have maps for in `boxMaps`; both are anything if no row of `maps` names one */
private[light] final case class LampList(origin: IVec3, count: Int, lamps: GpuAddress[LampRow], still: GpuAddress[LampGridRow], moving: GpuAddress[LampGridRow],
                                         sun: GpuUntypedAddress, sunLight: Int, lampPixels: Float, grids: Int, mapped: Int, maps: GpuAddress[LampMapRow],
                                         nextInLens: GpuAddress[Int], samplings: GpuAddress[ShadowSampling], boxes: GpuAddress[BoxRow], boxMaps: GpuAddress[LampMapRow],
                                         areLensesShared: Int, pad: Pad[4] = Pad()) derives GpuStruct

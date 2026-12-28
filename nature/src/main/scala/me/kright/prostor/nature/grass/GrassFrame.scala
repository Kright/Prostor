package me.kright.prostor.nature.grass

import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.{GroundView, WindView}
import me.kright.prostor.vulkan.struct.{FixedArray, GpuAddress, GpuStruct, Pad}

/** What all blades read, written once a frame.
 *
 * @param pixel   radians, see [[GrassThinning]]
 * @param eyeX    metres from the zero of the world
 * @param presses of [[GrassPresses]], `pressCount` of them */
private[nature] final case class GrassFrame(green: LinearColor, tall: Float,
                                            dry: LinearColor, end: Float,
                                            heath: LinearColor, pixel: Float,
                                            eyeX: Float, eyeY: Float, eyeZ: Float, flowers: Float,
                                            rockUnder: Float, heathFrom: Float, sandTo: Float, snowFrom: Float,
                                            ground: GpuAddress[GroundView], wind: GpuAddress[WindView],
                                            pressCount: Int, presses: FixedArray[Float, 32], pad: Pad[12] = Pad()) derives GpuStruct

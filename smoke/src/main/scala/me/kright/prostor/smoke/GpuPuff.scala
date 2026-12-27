package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}
import me.kright.prostor.vulkan.struct.GpuStruct

/** A puff as shaders read it.
 *
 * @param center   m from the origin of the frame
 * @param density  in its middle, 1/m
 * @param nearest  m from the eye to its near side, 0 inside: they come in this order
 * @param billows  as in [[SmokeKind]], less with age
 * @param fineness as in [[SmokeKind]]
 * @param color    8 bits for each share, red the lowest */
private[smoke] final case class GpuPuff(center: Pga3dVector, radius: Float, rotor: Pga3dRotor, detail: Pga3dVector, density: Float,
                                        nearest: Float, billows: Float, fineness: Float, color: Int) derives GpuStruct

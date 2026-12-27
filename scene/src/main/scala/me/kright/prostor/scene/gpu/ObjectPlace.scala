package me.kright.prostor.scene.gpu

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}
import me.kright.prostor.vulkan.struct.{GpuStruct, IVec3}

/** What the vertex shaders of all passes read of an object that is drawn.
 *
 * @param material the number of its [[MaterialRow]] */
final case class ObjectPlace(metres: IVec3, material: Int, inside: Pga3dVector, scale: Float, rotor: Pga3dRotor) derives GpuStruct, CanEqual

package me.kright.prostor.light.shadow

import me.kright.gametools.pga3d.{Pga3dPlane, Pga3dVector}
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

/** A [[PreciseBox]] as shaders read it. A place from the origin of the frame, put into the planes, gives metres from the middle along the axes.
 *
 * @param halfSize metres */
private[light] final case class BoxRow(x: Pga3dPlane, y: Pga3dPlane, z: Pga3dPlane, halfSize: Pga3dVector, pad: Pad[4] = Pad()) derives GpuStruct

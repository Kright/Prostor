package me.kright.prostor.scene.cull

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.scene.gpu.{ObjectBounds, ObjectLod}
import me.kright.prostor.scene.LodVersion
import me.kright.prostor.vulkan.struct.*

/** @param origin of the frame
 * @param inside the viewpoint, from the origin
 * @param own    the parameters of the [[LodRule]]
 * @param lods    good if `hasLods` is not 0
 * @param coverage of each bucket, the ordinal of a [[MaterialCoverage]] */
private[scene] final case class VersionsPush(origin: IVec3, objects: Int, inside: Pga3dVector, pixelAngle: Float,
                                             bounds: GpuAddress[ObjectBounds], versions: GpuAddress[LodVersion], own: GpuUntypedAddress,
                                             coverage: GpuAddress[Int],
                                             chosen: GpuOutput[ChosenVersion], lods: GpuAddress[ObjectLod], hasLods: Int, pad: Pad[12] = Pad()) derives GpuStruct

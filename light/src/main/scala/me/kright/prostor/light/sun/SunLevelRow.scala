package me.kright.prostor.light.sun

import me.kright.gametools.pga3d.Pga3dPlane
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture, Pad}

/** A [[SunLevel]] as `sun_shadow` reads it. A place from the origin of the frame, put into the first three, gives its column and row in the
 * image, in texels and not wrapped, and its depth.
 *
 * @param shownX    from here to `shownEndX` and `shownEndY`, columns and rows, `shown` is read and not `still`
 * @param eyeX      column of the viewpoint, and so on
 * @param reach     texels from the viewpoint along each side to where the next level takes over
 * @param reachDeep the same in depth */
final case class SunLevelRow(column: Pga3dPlane, row: Pga3dPlane, depth: Pga3dPlane,
                             shownX: Float, shownY: Float, shownEndX: Float, shownEndY: Float,
                             eyeX: Float, eyeY: Float, eyeDepth: Float, reach: Float,
                             reachDeep: Float, still: GpuTexture, shown: GpuTexture, pad: Pad[4] = Pad()) derives GpuStruct

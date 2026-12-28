package me.kright.prostor.scene.cull

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.*

/** What a [[me.kright.prostor.scene.ReadyVersions]] says of one selection.
 *
 * @param made   by the number of a version
 * @param kinds  by the number of a bucket, 0 for one whose things need nothing made
 * @param stamps by the number of a version
 * @param wanted as [[WantedVersions]] reads it
 * @param eye    from the origin of the frame
 * @param metres from the eye to the sphere of a thing: what is farther needs nothing
 * @param time   for `stamps`; 0 where nobody is to be told
 * @param binds  0 where any version may be drawn all the same */
private[prostor] final case class ReadyVersionsFrame(made: GpuAddress[VersionMade], kinds: GpuAddress[Int], stamps: GpuOutput[Int], wanted: GpuOutput[Int],
                                                     eye: Pga3dVector, metres: Float, time: Int, binds: Int, pad: Pad[8] = Pad()) derives GpuStruct

package me.kright.prostor.scene.cull

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, GpuTextureArray, Pad}

/** @param views    as `cull.views`
 * @param coverage of the material of each bucket
 * @param displays how many lists are of what each of them sees; as many after them are what the depth is drawn of next */
private[scene] final case class CullUncoveredPush(cull: CullPush, views: GpuAddress[PyramidView], coverage: GpuAddress[Int], pyramid: GpuTextureArray,
                                                  displays: Int, pad: Pad[8] = Pad()) derives GpuStruct

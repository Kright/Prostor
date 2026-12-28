package me.kright.prostor.scene.mirror

import me.kright.prostor.view.GpuView
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStorageImage, GpuStruct, GpuTexture, IVec2}

/** @param view   of the camera under the level
 *  @param corner of what it has drawn, texels, as `size` is
 *  @param level  metres from the origin of the frame, up */
private[scene] final case class LevelPush(view: GpuAddress[GpuView], corner: IVec2, size: IVec2, level: Float, color: GpuTexture, depth: GpuTexture, toSeen: GpuStorageImage, toDepth: GpuStorageImage, pad: Int = 0) derives GpuStruct

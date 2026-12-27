package me.kright.prostor.scene.cull

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct}

/** @param shown  [[DisplayCover.shown]]
 * @param groups of 64 objects that it knows of
 * @param displays as in [[CullUncoveredPush]] */
private[scene] final case class CullShownPush(cull: CullPush, shown: GpuAddress[Int], groups: Int, displays: Int) derives GpuStruct

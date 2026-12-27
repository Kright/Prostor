package me.kright.prostor.scene.cull

import me.kright.prostor.vulkan.struct.*

/** @param starts the numbers of commands, for each list, row and group; becomes where in its row each group begins */
private[scene] final case class StartsPush(starts: GpuOutput[Int], lengths: GpuOutput[Int], groups: Int, pad: Pad[4] = Pad()) derives GpuStruct

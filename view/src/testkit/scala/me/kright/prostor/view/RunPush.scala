package me.kright.prostor.view

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuOutput, Pad}

final case class RunPush[From, To](from: GpuAddress[From], to: GpuOutput[To], count: Int, pad: Pad[4] = Pad())

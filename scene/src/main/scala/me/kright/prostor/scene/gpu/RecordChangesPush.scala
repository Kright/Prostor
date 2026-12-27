package me.kright.prostor.scene.gpu

import me.kright.prostor.vulkan.struct.{GpuAddress, GpuOutput, Pad}

/** @param slots where in `to` each of `records` goes; none is there twice */
final case class RecordChangesPush[T](slots: GpuAddress[Int], records: GpuAddress[T], to: GpuOutput[T], count: Int, pad: Pad[4] = Pad())

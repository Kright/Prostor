package me.kright.prostor.vulkan.struct

final case class SpirvStruct(size: Int, fields: Seq[SpirvField]) derives CanEqual

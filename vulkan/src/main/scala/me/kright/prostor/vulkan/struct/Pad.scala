package me.kright.prostor.vulkan.struct

/** `Bytes` that carry nothing, a multiple of 4; zeros are written there. */
final case class Pad[Bytes <: Int]() derives CanEqual

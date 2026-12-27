package me.kright.prostor.vulkan.struct

/** the arrays of the bindless table */
enum GpuHandleKind derives CanEqual {
  case Texture, TextureArray, StorageImage, Sampler
}

package me.kright.prostor.vulkan.struct

/** An index into an array of the bindless table, `int` in GLSL. */
opaque type GpuHandle[Kind <: GpuHandleKind] = Int

type GpuTexture = GpuHandle[GpuHandleKind.Texture.type]
type GpuTextureArray = GpuHandle[GpuHandleKind.TextureArray.type]
type GpuStorageImage = GpuHandle[GpuHandleKind.StorageImage.type]
type GpuSampler = GpuHandle[GpuHandleKind.Sampler.type]


object GpuHandle {
  given [Kind <: GpuHandleKind]: CanEqual[GpuHandle[Kind], GpuHandle[Kind]] = CanEqual.derived

  inline def apply[Kind <: GpuHandleKind](index: Int): GpuHandle[Kind] = index

  extension [Kind <: GpuHandleKind](handle: GpuHandle[Kind]) inline def index: Int = handle
}

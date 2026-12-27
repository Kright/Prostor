package me.kright.prostor.vulkan.struct

/** A [[GpuTexture]] that says how it is read too: the index of a sampler, one more, stands in the bits over that of the texture. 0 there is a texture alone, any other handle
 * of the table. A shader takes the two apart before it asks the table. */
object SampledTexture {
  /** a table has no more textures */
  inline val textureBits = 22
  inline val samplerBits = 9

  def apply(texture: GpuTexture, sampler: GpuSampler): GpuTexture = GpuHandle(textureOf(texture).index | (sampler.index + 1) << textureBits)

  def textureOf(handle: GpuTexture): GpuTexture = GpuHandle(handle.index & ((1 << textureBits) - 1))
}

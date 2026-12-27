package me.kright.prostor.vulkan.struct

/** The address of data whose type the structure that holds it does not know: `uvec2` in GLSL, with no block declared for it. */
opaque type GpuUntypedAddress = Long


object GpuUntypedAddress {
  given CanEqual[GpuUntypedAddress, GpuUntypedAddress] = CanEqual.derived

  inline def apply(bits: Long): GpuUntypedAddress = bits

  extension (address: GpuUntypedAddress) inline def bits: Long = address
}

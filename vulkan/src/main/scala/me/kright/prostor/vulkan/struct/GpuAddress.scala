package me.kright.prostor.vulkan.struct

/** The address of an array of `T` that a shader only reads: `QuadAt quads;` in GLSL, `quads.at[i]`. */
opaque type GpuAddress[T] = Long


object GpuAddress {
  given [T]: CanEqual[GpuAddress[T], GpuAddress[T]] = CanEqual.derived

  inline def apply[T](bits: Long): GpuAddress[T] = bits

  extension [T](address: GpuAddress[T]) {
    inline def bits: Long = address

    /** for who holds it and does not know the type */
    inline def untyped: GpuUntypedAddress = GpuUntypedAddress(address)
  }
}

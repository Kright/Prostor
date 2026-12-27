package me.kright.prostor.vulkan.struct

/** The address of an array of `T` that a shader writes: `QuadOut quads;` in GLSL, `quads.at[i]`. */
opaque type GpuOutput[T] = Long


object GpuOutput {
  given [T]: CanEqual[GpuOutput[T], GpuOutput[T]] = CanEqual.derived

  inline def apply[T](bits: Long): GpuOutput[T] = bits

  extension [T](output: GpuOutput[T]) inline def bits: Long = output
}

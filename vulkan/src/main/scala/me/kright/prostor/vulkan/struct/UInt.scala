package me.kright.prostor.vulkan.struct

/** `uint` */
opaque type UInt = Int


object UInt {
  given CanEqual[UInt, UInt] = CanEqual.derived

  inline def apply(bits: Int): UInt = bits

  extension (value: UInt) inline def bits: Int = value
}

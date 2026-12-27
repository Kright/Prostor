package me.kright.prostor.vulkan.struct

/** `T name[Length]` */
final case class FixedArray[T, Length <: Int](elements: Array[T])(using length: ValueOf[Length]) {
  require(elements.length == length.value, s"${elements.length} elements for an array of ${length.value}")
}

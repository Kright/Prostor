package me.kright.prostor.vulkan

import scala.collection.immutable.ArraySeq

private[vulkan] enum SpirvType derives CanEqual {
  /** a scalar, a vector, a matrix, an image or a sampler: all there is to know is in its name in GLSL */
  case Plain(glsl: String, bytes: Int)
  /** @param length 0 for `[]` */
  case Repeated(element: SpirvType, length: Int, stride: Int)
  case Struct(name: String, members: ArraySeq[SpirvMember])
  /** what it points to may be declared later and refer to the pointer: [[SpirvModule.targetOf]] */
  case Pointer(id: Int, storageClass: Int)
}

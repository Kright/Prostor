package me.kright.prostor.vulkan

/** @param name as Vulkan has it */
final case class FeatureBit(struct: FeatureStruct, name: String) derives CanEqual {
  /** asked for by a device: it loads the natives of LWJGL, and a program says what it needs before it says where they lie */
  lazy val offset: Int = struct.offsetOf(name)
}

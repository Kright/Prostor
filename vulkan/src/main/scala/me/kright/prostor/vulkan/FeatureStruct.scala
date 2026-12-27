package me.kright.prostor.vulkan

import org.lwjgl.vulkan.*

/** a struct of Vulkan whose fields are features */
enum FeatureStruct(private val ofLwjgl: Class[?]) derives CanEqual {
  case Core extends FeatureStruct(classOf[VkPhysicalDeviceFeatures])
  case Vulkan11 extends FeatureStruct(classOf[VkPhysicalDeviceVulkan11Features])
  case Vulkan12 extends FeatureStruct(classOf[VkPhysicalDeviceVulkan12Features])
  case Vulkan13 extends FeatureStruct(classOf[VkPhysicalDeviceVulkan13Features])
  case AccelerationStructure extends FeatureStruct(classOf[VkPhysicalDeviceAccelerationStructureFeaturesKHR])
  case RayQuery extends FeatureStruct(classOf[VkPhysicalDeviceRayQueryFeaturesKHR])
  case Barycentrics extends FeatureStruct(classOf[VkPhysicalDeviceFragmentShaderBarycentricFeaturesKHR])

  /** in bytes; LWJGL keeps it in a constant with the name of the field in capitals */
  def offsetOf(field: String): Int = ofLwjgl.getField(field.toUpperCase(java.util.Locale.ROOT)).getInt(null)
}

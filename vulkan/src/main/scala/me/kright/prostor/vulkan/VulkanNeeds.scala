package me.kright.prostor.vulkan

import java.nio.file.Path
import scala.collection.immutable.ArraySeq

/** What a program asks of a device over [[VulkanNeeds.always]]; a device that lacks any of it is refused.
 *
 * @param without      treated as lacking on a device that has them, to test their substitutes
 * @param extensions   of the device
 * @param textures     slots of the table for each of `textures`, `arrays` and `storages`; fewer where the device has no more
 * @param stagingBytes the memory uploads are written into; a larger write gets its own
 * @param loadedBytes  of one submit, by loaders that call [[VulkanUploads.awaitRoom]]
 * @param heapBytes    as if no heap of the device were larger, to test what a program does when memory is short
 * @param pipelineFolder of the program alone or of several: [[VulkanPipelineCache]] keeps there what the driver has made of the shaders; null for no file */
final case class VulkanNeeds(features: Set[VulkanFeature] = Set.empty,
                             without: Set[VulkanFeature] = Set.empty,
                             extensions: ArraySeq[String] = ArraySeq.empty,
                             textures: Int = 16 * 1024,
                             stagingBytes: Long = 64 * 1024 * 1024,
                             loadedBytes: Long = 16 * 1024 * 1024,
                             heapBytes: Long = Long.MaxValue,
                             pipelineFolder: Path | Null = null) {
  require(features.intersect(without).isEmpty, s"both needed and hidden: ${features.intersect(without).mkString(", ")}")
  require(textures > 0, s"a table of $textures textures")
  require(heapBytes > 0, s"heaps of $heapBytes bytes")
}


object VulkanNeeds {
  private val table = "the table of textures"

  /** what the wrapper cannot do without */
  val always: ArraySeq[(bit: FeatureBit, reason: String)] = ArraySeq(
    (FeatureBit(FeatureStruct.Vulkan12, "descriptorIndexing"), table),
    (FeatureBit(FeatureStruct.Vulkan12, "runtimeDescriptorArray"), table),
    (FeatureBit(FeatureStruct.Core, "shaderSampledImageArrayDynamicIndexing"), table),
    (FeatureBit(FeatureStruct.Vulkan12, "shaderSampledImageArrayNonUniformIndexing"), table),
    (FeatureBit(FeatureStruct.Vulkan12, "descriptorBindingPartiallyBound"), table),
    (FeatureBit(FeatureStruct.Vulkan12, "descriptorBindingUpdateUnusedWhilePending"), table),
    (FeatureBit(FeatureStruct.Vulkan12, "descriptorBindingSampledImageUpdateAfterBind"), table),
    (FeatureBit(FeatureStruct.Vulkan12, "descriptorBindingStorageImageUpdateAfterBind"), table),
    (FeatureBit(FeatureStruct.Core, "shaderStorageImageArrayDynamicIndexing"), "storage images in the table"),
    (FeatureBit(FeatureStruct.Vulkan12, "bufferDeviceAddress"), "buffers read by address"),
    (FeatureBit(FeatureStruct.Vulkan12, "timelineSemaphore"), "tickets"),
    (FeatureBit(FeatureStruct.Vulkan13, "synchronization2"), "barriers"),
    (FeatureBit(FeatureStruct.Vulkan13, "dynamicRendering"), "render passes"),
    (FeatureBit(FeatureStruct.Vulkan11, "multiview"), "passes into several layers"),
    (FeatureBit(FeatureStruct.Vulkan13, "shaderDemoteToHelperInvocation"), "`discard` in a shader"),
  )

  def lacking(need: (bit: FeatureBit, reason: String)): String = s"no `${need.bit.name}`, needed for ${need.reason}"
}

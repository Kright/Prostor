package me.kright.prostor.loading

import me.kright.prostor.importer.ImportSettings
import me.kright.prostor.scene.Scene
import me.kright.prostor.vulkan.{VulkanDevice, VulkanFeature}

private[loading] object SceneImport {
  /** The one place that says what this scene on this device takes: two loaders that asked for others would prepare and keep a file twice. */
  def settings(scene: Scene, maxImageBytes: Long)(using device: VulkanDevice): ImportSettings =
    ImportSettings(compress = device.has(VulkanFeature.TextureCompressionBc), meshlets = scene.geometry.hasMeshlets, maxImageBytes)
}

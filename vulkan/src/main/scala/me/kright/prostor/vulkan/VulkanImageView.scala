package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.struct.{GpuHandle, GpuHandleKind, GpuStorageImage, GpuTexture, GpuTextureArray}

/** some mips and layers of an image; made by [[VulkanImage.view]] and freed with the image */
final class VulkanImageView private[vulkan](val image: VulkanImage,
                                            val mips: Range,
                                            val layers: Range,
                                            val format: VulkanFormat,
                                            val handle: Long) {
  val firstMip: Int = mips.head
  val mipCount: Int = mips.length
  val firstLayer: Int = layers.head
  val layerCount: Int = layers.length

  /** of its first mip */
  val width: Int = image.info.widthAt(firstMip)
  val height: Int = image.info.heightAt(firstMip)

  /** of all its mips, layers and samples, without gaps */
  val bytes: Long = mips.map(image.levelBytes).sum * layerCount * image.info.samples

  /** One picture in `textures` of the table, a layer of an array too. This and the two below take a slot at the first call, which is
   * freed with the image. */
  lazy val texture: GpuTexture = slot(GpuHandleKind.Texture)

  /** in `arrays`; of one layer too */
  lazy val textureArray: GpuTextureArray = slot(GpuHandleKind.TextureArray)

  /** one mip of one layer in `storages`, for a bracket after `list.writes(view)` */
  lazy val storage: GpuStorageImage = slot(GpuHandleKind.StorageImage)

  def overlaps(other: VulkanImageView): Boolean = {
    (image eq other.image) &&
      firstMip < other.firstMip + other.mipCount && other.firstMip < firstMip + mipCount &&
      firstLayer < other.firstLayer + other.layerCount && other.firstLayer < firstLayer + layerCount
  }

  override def toString: String = {
    val isWhole = mipCount == image.info.mipLevels && layerCount == image.arrayLayers
    val part = if (isWhole) image.label else s"${image.label} (mips ${mips.head}..${mips.last}, layers ${layers.head}..${layers.last})"
    if (format == image.info.format) part else s"$part as $format"
  }

  /** a `VkImageView` of the same, as an array or as one picture */
  private[vulkan] def handleAs(isArray: Boolean): Long = {
    if (isArray == image.info.layers > 0) handle else image.synchronized(image.addView(mips, layers, format, isArray))
  }

  private def slot[Kind <: GpuHandleKind & Singleton](kind: Kind): GpuHandle[Kind] = {
    val isStorage = kind == GpuHandleKind.StorageImage
    val isArray = kind == GpuHandleKind.TextureArray
    require(image.info.samples == 1, s"$this has ${image.info.samples} samples and no slot in the table: it is resolved first")
    require(isArray || layerCount == 1, s"$this has $layerCount layers: `textureArray` is for them, `texture` and `storage` are for one")
    require(isStorage || image.rest == VulkanImageUse.Sampled, s"$this rests as ${image.rest} and not as Sampled, a shader reads a copy of it")
    require(!isStorage || mipCount == 1, s"$this has $mipCount mips: a shader writes one, `view(mips = 0 to 0)`")
    require(!isStorage || image.isStorage(format), s"$this is written by no shader: that needs `storage = true` and a format the device can write")

    image.synchronized(image.device.table.add(kind, this))
  }
}

package me.kright.prostor.importer.cache

import me.kright.prostor.importer.ImageCache
import me.kright.prostor.model.{TexelFormat, TexelImage}

/** A file of [[ImageCache]], and what must be in it. */
final case class PackedImage(name: String, content: String, width: Int, height: Int, format: TexelFormat, srgb: Boolean, levelCount: Int)
  derives PackedCodec, CanEqual {
  /** the first level whose texels are no smaller than the grain, or one before it that has [[PackedImage.leastSide]] texels
   *
   * @param texel metres that one of level 0 takes
   * @param grain metres, 0 for all levels */
  def levelFor(texel: Double, grain: Double): Int = {
    var level = 0
    var metres = texel
    while (metres < grain && level + 1 < levelCount && (Math.max(width, height) >> (level + 1)) >= PackedImage.leastSide) {
      level += 1
      metres *= 2
    }
    level
  }

  /** without the levels before `first` */
  def from(first: Int): PackedImage =
    if (first == 0) this else copy(width = Math.max(width >> first, 1), height = Math.max(height >> first, 1), levelCount = levelCount - first)

  /** of all texels */
  def bytes: Long = (0 until levelCount).map(level => format.byteSize(Math.max(width >> level, 1), Math.max(height >> level, 1))).sum
}

object PackedImage {
  /** an image has never less */
  inline val leastSide = 128

  def apply(image: TexelImage): PackedImage =
    PackedImage(image.name, ImageCache.contentOf(image), image.width, image.height, image.format, image.srgb, image.levels.size)
}

package me.kright.prostor.importer.files

import me.kright.prostor.model.TexelFormat

/** `VkFormat`, by which KTX2 names what is in a file. */
object Ktx2Format {
  private val numbers: Map[(format: TexelFormat, srgb: Boolean), Int] = Map(
    (format = TexelFormat.Rgba8, srgb = false) -> 37,
    (format = TexelFormat.Rgba8, srgb = true) -> 43,
    (format = TexelFormat.Bc1, srgb = false) -> 133,
    (format = TexelFormat.Bc1, srgb = true) -> 134,
    (format = TexelFormat.Bc2, srgb = false) -> 135,
    (format = TexelFormat.Bc2, srgb = true) -> 136,
    (format = TexelFormat.Bc3, srgb = false) -> 137,
    (format = TexelFormat.Bc3, srgb = true) -> 138,
    (format = TexelFormat.Bc5, srgb = false) -> 141,
    (format = TexelFormat.Bc7, srgb = false) -> 145,
    (format = TexelFormat.Bc7, srgb = true) -> 146)

  def of(format: TexelFormat, srgb: Boolean): Int =
    numbers.getOrElse((format = format, srgb = srgb), throw IllegalArgumentException(s"there is no $format in sRGB"))

  def find(vkFormat: Int): Option[(format: TexelFormat, srgb: Boolean)] =
    numbers.collectFirst { case (kind, number) if number == vkFormat => kind }
}

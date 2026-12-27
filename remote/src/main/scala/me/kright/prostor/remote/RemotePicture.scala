package me.kright.prostor.remote

import me.kright.prostor.vulkan.VulkanPng

import java.lang.foreign.{MemorySegment, ValueLayout}

/** @param rgba four bytes a pixel, rows from the top, encoded for a display of sRGB; alpha is not looked at */
final class RemotePicture(val width: Int, val height: Int, val rgba: Array[Byte]) {
  require(rgba.length == 4 * width * height, s"${rgba.length} bytes for a picture of $width x $height")

  /** any thread: not the one of the loop, for it takes tens of milliseconds */
  private[remote] def png: Array[Byte] = VulkanPng.encode(width, height, MemorySegment.ofArray(rgba))

  /** a pixel of it is the mean of `side` × `side` of these; what is left over at the right and at the bottom is cut off */
  def smaller(side: Int): RemotePicture = if (side == 1) this else {
    val (wide, high) = (width / side, height / side)
    val means = new Array[Byte](4 * wide * high)
    for (y <- 0 until high; x <- 0 until wide; channel <- 0 until 4) {
      var sum = 0
      var i = 0
      while (i < side * side) {
        sum += rgba(4 * ((y * side + i / side) * width + x * side + i % side) + channel) & 0xff
        i += 1
      }
      means(4 * (y * wide + x) + channel) = ((sum + side * side / 2) / (side * side)).toByte
    }
    new RemotePicture(wide, high, means)
  }
}


object RemotePicture {
  /** copies a rectangle out of `rgba`, rows of `rowWidth` pixels */
  private[remote] def of(rgba: MemorySegment, rowWidth: Int, x: Int, y: Int, width: Int, height: Int): RemotePicture = {
    val bytes = new Array[Byte](4 * width * height)
    for (row <- 0 until height) MemorySegment.copy(rgba, ValueLayout.JAVA_BYTE, 4L * ((y + row).toLong * rowWidth + x), bytes, 4 * row * width, 4 * width)
    new RemotePicture(width, height, bytes)
  }
}

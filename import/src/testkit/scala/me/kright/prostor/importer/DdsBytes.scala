package me.kright.prostor.importer

import me.kright.prostor.model.{TexelFormat, TexelImage}

import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN

/** DDS files as programs write them. */
object DdsBytes {
  private val codes = Map(TexelFormat.Bc1 -> "DXT1", TexelFormat.Bc2 -> "DXT3", TexelFormat.Bc3 -> "DXT5", TexelFormat.Bc5 -> "ATI2")

  /** @param dxgi 0 for a file without the header of DX10 */
  def of(image: TexelImage, dxgi: Int = 0): Array[Byte] = {
    val headerBytes = if (dxgi == 0) 128 else 148
    val file = ByteBuffer.allocate(headerBytes + image.levels.map(_.byteSize).sum.toInt).order(LITTLE_ENDIAN)
    file.put("DDS ".getBytes).putInt(124).putInt(0xA1007).putInt(image.height).putInt(image.width).putInt(image.levels(0).byteSize.toInt)
    file.putInt(28, image.levels.size).putInt(76, 32).putInt(80, 4).putInt(108, 0x401008)
    file.position(84).put((if (dxgi == 0) codes(image.format) else "DX10").getBytes)
    if (dxgi != 0) file.putInt(128, dxgi).putInt(132, 3).putInt(140, 1)
    file.position(headerBytes)
    image.levels.foreach(level => file.put(level.toArray(JAVA_BYTE)))
    file.array
  }
}

package me.kright.prostor.sound.files

import me.kright.prostor.sound.SoundBlock

import java.nio.file.{Files, Path}
import java.nio.{ByteBuffer, ByteOrder}

private[sound] object WavWriter {
  def write(file: Path, left: Array[Float], right: Array[Float]): Unit = {
    val size = left.length * 8
    val bytes = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
    bytes.put("RIFF".getBytes).putInt(36 + size).put("WAVEfmt ".getBytes).putInt(16)
      .putShort(WavFile.floating.toShort).putShort(2.toShort).putInt(SoundBlock.rate).putInt(SoundBlock.rate * 8).putShort(8.toShort).putShort(32.toShort)
      .put("data".getBytes).putInt(size)
    for (i <- left.indices) bytes.putFloat(left(i)).putFloat(right(i))
    Files.write(file, bytes.array)
  }
}

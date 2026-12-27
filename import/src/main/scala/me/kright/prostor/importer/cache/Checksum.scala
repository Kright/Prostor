package me.kright.prostor.importer.cache

import me.kright.prostor.importer.ByteBuffers

import java.lang.foreign.MemorySegment
import java.util.zip.CRC32C
import scala.collection.immutable.ArraySeq

/** CRC32C, some 14 GB/s: against a disk that fails and a file that was cut, not against those who mean to deceive. */
private[importer] object Checksum {
  def of(bytes: Array[Byte]): Int = of(ArraySeq(MemorySegment.ofArray(bytes)))

  def of(memory: ArraySeq[MemorySegment]): Int = {
    val crc = new CRC32C
    for (part <- memory; bytes <- ByteBuffers.of(part)) crc.update(bytes)
    crc.getValue.toInt
  }
}

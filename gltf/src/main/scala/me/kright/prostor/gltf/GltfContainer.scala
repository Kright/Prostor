package me.kright.prostor.gltf

import me.kright.prostor.model.FileMemory

import java.lang.foreign.{Arena, MemorySegment}
import java.lang.foreign.ValueLayout.{JAVA_BYTE, JAVA_INT_UNALIGNED}
import java.nio.ByteOrder
import java.nio.file.{Files, Path}

/** The parts of a file: its JSON and, of a `.glb`, the bytes beside it. */
final class GltfContainer(val json: Array[Byte], val binary: Option[MemorySegment])

object GltfContainer {
  private val littleInt = JAVA_INT_UNALIGNED.withOrder(ByteOrder.LITTLE_ENDIAN)
  private inline val magic = 0x46546C67
  private inline val jsonChunk = 0x4E4F534A
  private inline val binaryChunk = 0x004E4942
  private inline val headerSize = 12
  private inline val chunkHeaderSize = 8

  /** a `.glb` is known by its first bytes, not by its name */
  def split(file: MemorySegment, place: GltfPlace): GltfContainer =
    if (isBinary(file)) splitBinary(file, place)
    else GltfContainer(text(file, place), binary = None)

  /** the same JSON, with no more of the file read than that */
  def json(file: Path, place: GltfPlace)(using Arena): Array[Byte] = {
    val head = FileMemory.read(file, headerSize + chunkHeaderSize)
    if (isBinary(head)) {
      val length = lengthOf(head, Files.size(file), place)
      val size = if (head.byteSize < headerSize + chunkHeaderSize) 0L else Integer.toUnsignedLong(head.get(littleInt, headerSize))
      val begin = FileMemory.read(file, Math.min(length, headerSize + chunkHeaderSize + size))
      text(firstChunk(begin.asSlice(headerSize), place), place)
    } else text(FileMemory.read(file), place)
  }

  private def isBinary(file: MemorySegment): Boolean = file.byteSize >= 4 && file.get(littleInt, 0) == magic

  private def splitBinary(file: MemorySegment, place: GltfPlace): GltfContainer = {
    val chunks = file.asSlice(headerSize, lengthOf(file, file.byteSize, place) - headerSize)
    val json = firstChunk(chunks, place)
    val rest = chunkHeaderSize + json.byteSize
    val second = if (rest + chunkHeaderSize <= chunks.byteSize) Some(chunk(chunks, rest, place)) else None
    GltfContainer(text(json, place), binary = second.filter(_.kind == binaryChunk).map(_.data))
  }

  /** of a whole file by its header
   *
   * @param size bytes that the file has */
  private def lengthOf(head: MemorySegment, size: Long, place: GltfPlace): Long = {
    if (head.byteSize < headerSize) place.refuse(s"the file is cut short, it has $size bytes")
    val version = head.get(littleInt, 4)
    if (version != 2) place.refuse(s"version $version of the binary container, not 2")
    val length = Integer.toUnsignedLong(head.get(littleInt, 8))
    if (length < headerSize || length > size) place.refuse(s"the file has $size bytes, its header says $length")
    length
  }

  private def firstChunk(chunks: MemorySegment, place: GltfPlace): MemorySegment = {
    val json = chunk(chunks, 0, place)
    if (json.kind != jsonChunk) place.refuse("the first chunk of the file is not JSON")
    json.data
  }

  private def chunk(chunks: MemorySegment, offset: Long, place: GltfPlace): (kind: Int, data: MemorySegment) = {
    val start = offset + chunkHeaderSize
    if (start > chunks.byteSize) place.refuse("the file has no chunks")
    val size = Integer.toUnsignedLong(chunks.get(littleInt, offset))
    if (size > chunks.byteSize - start) place.refuse(s"a chunk has $size bytes, there are ${chunks.byteSize - start}")
    (kind = chunks.get(littleInt, offset + 4), data = chunks.asSlice(start, size))
  }

  private def text(json: MemorySegment, place: GltfPlace): Array[Byte] = {
    if (json.byteSize > Int.MaxValue - 8) place.refuse(s"the JSON has ${json.byteSize} bytes")
    json.toArray(JAVA_BYTE)
  }
}

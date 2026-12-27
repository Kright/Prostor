package me.kright.prostor.gltf

import me.kright.prostor.gltf.json.{BufferViewJson, GltfFile}

import java.lang.foreign.MemorySegment
import scala.collection.mutable

/** Buffers, read when first asked for, and the views of them. */
final class GltfBytes(file: GltfFile, folder: GltfFolder, binary: Option[MemorySegment]) {
  private val buffers = mutable.HashMap.empty[Int, MemorySegment]

  def view(index: Int, place: GltfPlace): MemorySegment = {
    val json = viewJson(index, place)
    val whole = buffer(json.buffer, place)
    slice(whole, json.byteOffset, json.byteLength, s"buffer view $index", s"buffer ${json.buffer}", place)
  }

  def viewJson(index: Int, place: GltfPlace): BufferViewJson =
    place.element(file.bufferViews, index, "buffer view")

  /** of `outer` */
  def slice(outer: MemorySegment, offset: Long, size: Long, name: String, outerName: String, place: GltfPlace): MemorySegment = {
    if (offset < 0 || size < 1) place.refuse(s"$name has $size bytes at byte $offset")
    if (size > outer.byteSize || offset > outer.byteSize - size) {
      place.refuse(s"$name ends at byte ${BigInt(offset) + size}, its $outerName has ${outer.byteSize}")
    }
    outer.asSlice(offset, size)
  }

  private def buffer(index: Int, place: GltfPlace): MemorySegment = {
    val json = place.element(file.buffers, index, "buffer")
    buffers.getOrElseUpdate(index, {
      val own = place / s"buffer $index"
      val whole = json.uri match {
        case Some(uri) => folder.fetch(uri, own)
        case None if index == 0 && binary.isDefined => binary.get
        case None => own.refuse("it has neither a URI nor a chunk of a .glb")
      }
      if (json.byteLength < 1 || json.byteLength > whole.byteSize) {
        own.refuse(s"its length is ${json.byteLength}, there are ${whole.byteSize} bytes")
      }
      whole.asSlice(0, json.byteLength)
    })
  }
}

package me.kright.prostor.gltf.json

final case class BufferViewJson(buffer: Int, byteOffset: Long = 0, byteLength: Long, byteStride: Option[Int] = None)

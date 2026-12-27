package me.kright.prostor.gltf.json

final case class AccessorJson(bufferView: Option[Int] = None,
                              byteOffset: Long = 0,
                              componentType: Int,
                              normalized: Boolean = false,
                              count: Int,
                              `type`: String,
                              sparse: Option[SparseJson] = None)

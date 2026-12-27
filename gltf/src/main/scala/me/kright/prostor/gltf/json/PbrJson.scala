package me.kright.prostor.gltf.json

import scala.collection.immutable.ArraySeq

final case class PbrJson(baseColorFactor: Option[ArraySeq[Double]] = None,
                         baseColorTexture: Option[TextureInfoJson] = None,
                         metallicFactor: Double = 1,
                         roughnessFactor: Double = 1,
                         metallicRoughnessTexture: Option[TextureInfoJson] = None)

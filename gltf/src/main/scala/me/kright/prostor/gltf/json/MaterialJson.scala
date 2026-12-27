package me.kright.prostor.gltf.json

import scala.collection.immutable.ArraySeq

final case class MaterialJson(name: Option[String] = None,
                              pbrMetallicRoughness: Option[PbrJson] = None,
                              normalTexture: Option[TextureInfoJson] = None,
                              occlusionTexture: Option[TextureInfoJson] = None,
                              emissiveTexture: Option[TextureInfoJson] = None,
                              emissiveFactor: Option[ArraySeq[Double]] = None,
                              alphaMode: String = "OPAQUE",
                              alphaCutoff: Double = 0.5,
                              doubleSided: Boolean = false,
                              extensions: JsonObject = JsonObject.empty,
                              extras: JsonObject = JsonObject.empty)

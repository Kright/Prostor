package me.kright.prostor.gltf.json

final case class TextureJson(sampler: Option[Int] = None, source: Option[Int] = None, extensions: JsonObject = JsonObject.empty)

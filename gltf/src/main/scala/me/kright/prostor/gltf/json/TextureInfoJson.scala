package me.kright.prostor.gltf.json

/**
 * @param scale    of a normal map only
 * @param strength of an occlusion map only
 */
final case class TextureInfoJson(index: Int,
                                 texCoord: Int = 0,
                                 scale: Double = 1,
                                 strength: Double = 1,
                                 extensions: JsonObject = JsonObject.empty)

package me.kright.prostor.gltf

import me.kright.prostor.gltf.json.{TextureInfoJson, TextureTransformJson}
import me.kright.prostor.model.{Texture, Uv, UvTransform}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/**
 * The maps of one material. A vertex has one uv and a material one transform of it, so the first map that is read decides both: another set of
 * uv drops a map, another transform is ignored.
 */
final class GltfMaps(textures: GltfTextures, notes: mutable.Growable[String], place: GltfPlace) {
  private var decided: Option[(uvSet: Int, transform: UvTransform)] = None

  def uvSet: Int = decided.fold(0)(_.uvSet)

  def transform: UvTransform = decided.fold(UvTransform.identity)(_.transform)

  def read(name: String, info: Option[TextureInfoJson]): Texture | Null =
    info match {
      case None => null
      case Some(json) => read(json, place / name)
    }

  private def read(json: TextureInfoJson, own: GltfPlace): Texture | Null = {
    val texture = textures(json.index, own)
    if (texture == null) return null

    val extension = GltfJson.extension[TextureTransformJson](json.extensions, GltfExtensions.textureTransform, own)
    val ownSet = extension.flatMap(_.texCoord).getOrElse(json.texCoord)
    val ownTransform = extension.fold(UvTransform.identity)(uvTransform(_, own))

    if (decided.isEmpty) decided = Some((uvSet = ownSet, transform = ownTransform))
    if (ownSet != uvSet) {
      notes += own.note(s"left out, it reads TEXCOORD_$ownSet and the maps before it TEXCOORD_$uvSet")
      return null
    }
    if (ownTransform != transform) notes += own.note(s"its ${GltfExtensions.textureTransform} ignored, that of the maps before it is taken")
    texture
  }

  private def uvTransform(json: TextureTransformJson, own: GltfPlace): UvTransform = {
    val offset = own.numbers(json.offset.getOrElse(ArraySeq(0.0, 0.0)), 2, "offset")
    val scale = own.numbers(json.scale.getOrElse(ArraySeq(1.0, 1.0)), 2, "scale")
    UvTransform(Uv(offset(0), offset(1)), rotation = -own.finite(json.rotation, "rotation"), Uv(scale(0), scale(1)))
  }
}

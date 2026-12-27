package me.kright.prostor.gltf

import me.kright.prostor.gltf.json.{GltfFile, SamplerJson, TextureDdsJson}
import me.kright.prostor.model.{EncodedImage, StreamMemory, Texture, Wrap}

import java.lang.foreign.Arena
import scala.collection.mutable

/** Textures and images, read when a material asks for them, each once; images stay as they are in the file.
 *
 * @param folder of images, whose arena is that of the model */
final class GltfTextures(file: GltfFile, folder: GltfFolder, bytes: GltfBytes, notes: mutable.Growable[String])(using Arena) {
  private val textures = mutable.HashMap.empty[Int, Texture | Null]
  private val images = mutable.HashMap.empty[Int, EncodedImage]

  /** null when the only source of the texture is an extension that is not read */
  def apply(index: Int, place: GltfPlace): Texture | Null =
    textures.getOrElseUpdate(index, {
      val json = place.element(file.textures, index, "texture")
      val own = place / s"texture $index"
      val sampler = json.sampler.map(own.element(file.samplers, _, "sampler")).getOrElse(SamplerJson())
      // what stands beside it is for readers without the extension
      val dds = GltfJson.extension[TextureDdsJson](json.extensions, GltfExtensions.textureDds, own).map(_.source)
      dds.orElse(json.source) match {
        case Some(source) =>
          Texture(image(source, own),
            wrapU = wrap(sampler.wrapS, own),
            wrapV = wrap(sampler.wrapT, own),
            smooth = !sampler.magFilter.contains(GltfTextures.nearest))
        case None =>
          notes += own.note("left out, it has no source that is read here")
          null
      }
    })

  private def image(index: Int, place: GltfPlace): EncodedImage =
    images.getOrElseUpdate(index, {
      val json = place.element(file.images, index, "image")
      val own = place / GltfPlace.label("image", index, json.name)
      val memory = (json.uri, json.bufferView) match {
        case (Some(uri), None) => folder.fetch(uri, own)
        case (None, Some(view)) => own.checked(StreamMemory.copy(bytes.view(view, own)))
        case _ => own.refuse("it needs either a URI or a buffer view")
      }
      if (memory.byteSize > Int.MaxValue - 8) own.refuse(s"it has ${memory.byteSize} bytes")
      if (!GltfTextures.signatures.exists(StreamMemory.startsWith(memory, _))) own.refuse("it is neither PNG, JPEG nor DDS")

      val fileName = json.uri.filterNot(GltfFolder.isData)
      EncodedImage(json.name.orElse(fileName).getOrElse(s"image $index"), memory)
    })

  private def wrap(code: Int, place: GltfPlace): Wrap =
    code match {
      case 10497 => Wrap.Repeat
      case 33071 => Wrap.Clamp
      case 33648 => Wrap.Mirror
      case _ => place.refuse(s"there is no wrapping mode $code")
    }
}

object GltfTextures {
  private inline val nearest = 9728

  private val signatures = Array(
    Array(0x89, 'P', 'N', 'G').map(_.toByte),
    Array(0xFF, 0xD8, 0xFF).map(_.toByte),
    Array('D', 'D', 'S', ' ').map(_.toByte))
}

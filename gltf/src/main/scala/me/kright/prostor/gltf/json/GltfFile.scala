package me.kright.prostor.gltf.json

import com.github.plokhotnyuk.jsoniter_scala.core.JsonValueCodec
import com.github.plokhotnyuk.jsoniter_scala.macros.{CodecMakerConfig, JsonCodecMaker}
import me.kright.prostor.gltf.json.WholeNumbers.given

import scala.collection.immutable.ArraySeq

/** The JSON of a file as it is; the classes of this package keep the names of the specification and only the fields that are read. */
final case class GltfFile(asset: AssetJson,
                          extensionsUsed: ArraySeq[String] = ArraySeq.empty,
                          extensionsRequired: ArraySeq[String] = ArraySeq.empty,
                          scene: Option[Int] = None,
                          scenes: ArraySeq[SceneJson] = ArraySeq.empty,
                          nodes: ArraySeq[NodeJson] = ArraySeq.empty,
                          meshes: ArraySeq[MeshJson] = ArraySeq.empty,
                          accessors: ArraySeq[AccessorJson] = ArraySeq.empty,
                          bufferViews: ArraySeq[BufferViewJson] = ArraySeq.empty,
                          buffers: ArraySeq[BufferJson] = ArraySeq.empty,
                          materials: ArraySeq[MaterialJson] = ArraySeq.empty,
                          textures: ArraySeq[TextureJson] = ArraySeq.empty,
                          samplers: ArraySeq[SamplerJson] = ArraySeq.empty,
                          images: ArraySeq[ImageJson] = ArraySeq.empty,
                          animations: ArraySeq[JsonObject] = ArraySeq.empty,
                          cameras: ArraySeq[JsonObject] = ArraySeq.empty)

object GltfFile {
  given JsonValueCodec[GltfFile] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(true))
}

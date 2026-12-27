package me.kright.prostor.gltf.json

import com.github.plokhotnyuk.jsoniter_scala.core.JsonValueCodec
import com.github.plokhotnyuk.jsoniter_scala.macros.{CodecMakerConfig, JsonCodecMaker}
import me.kright.prostor.gltf.json.WholeNumbers.given

import scala.collection.immutable.ArraySeq

/** `KHR_materials_specular` */
final case class SpecularJson(specularFactor: Double = 1, specularTexture: Option[TextureInfoJson] = None,
                              specularColorFactor: Option[ArraySeq[Double]] = None, specularColorTexture: Option[TextureInfoJson] = None)

object SpecularJson {
  given JsonValueCodec[SpecularJson] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(true))
}

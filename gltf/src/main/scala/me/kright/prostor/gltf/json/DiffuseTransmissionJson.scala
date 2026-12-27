package me.kright.prostor.gltf.json

import com.github.plokhotnyuk.jsoniter_scala.core.JsonValueCodec
import com.github.plokhotnyuk.jsoniter_scala.macros.{CodecMakerConfig, JsonCodecMaker}
import me.kright.prostor.gltf.json.WholeNumbers.given

import scala.collection.immutable.ArraySeq

/** `KHR_materials_diffuse_transmission` */
final case class DiffuseTransmissionJson(diffuseTransmissionFactor: Double = 0, diffuseTransmissionTexture: Option[TextureInfoJson] = None,
                                         diffuseTransmissionColorFactor: Option[ArraySeq[Double]] = None,
                                         diffuseTransmissionColorTexture: Option[TextureInfoJson] = None)

object DiffuseTransmissionJson {
  given JsonValueCodec[DiffuseTransmissionJson] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(true))
}

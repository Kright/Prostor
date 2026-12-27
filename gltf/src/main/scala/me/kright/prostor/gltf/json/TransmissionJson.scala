package me.kright.prostor.gltf.json

import com.github.plokhotnyuk.jsoniter_scala.core.JsonValueCodec
import com.github.plokhotnyuk.jsoniter_scala.macros.{CodecMakerConfig, JsonCodecMaker}
import me.kright.prostor.gltf.json.WholeNumbers.given

/** `KHR_materials_transmission` */
final case class TransmissionJson(transmissionFactor: Double = 0, transmissionTexture: Option[TextureInfoJson] = None)

object TransmissionJson {
  given JsonValueCodec[TransmissionJson] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(true))
}

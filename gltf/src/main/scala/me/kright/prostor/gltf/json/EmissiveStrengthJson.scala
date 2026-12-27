package me.kright.prostor.gltf.json

import com.github.plokhotnyuk.jsoniter_scala.core.JsonValueCodec
import com.github.plokhotnyuk.jsoniter_scala.macros.{CodecMakerConfig, JsonCodecMaker}

/** `KHR_materials_emissive_strength` */
final case class EmissiveStrengthJson(emissiveStrength: Double = 1)

object EmissiveStrengthJson {
  given JsonValueCodec[EmissiveStrengthJson] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(true))
}

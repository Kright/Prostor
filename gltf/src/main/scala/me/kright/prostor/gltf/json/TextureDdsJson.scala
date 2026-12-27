package me.kright.prostor.gltf.json

import com.github.plokhotnyuk.jsoniter_scala.core.JsonValueCodec
import com.github.plokhotnyuk.jsoniter_scala.macros.{CodecMakerConfig, JsonCodecMaker}
import me.kright.prostor.gltf.json.WholeNumbers.given

/** `MSFT_texture_dds` */
final case class TextureDdsJson(source: Int)

object TextureDdsJson {
  given JsonValueCodec[TextureDdsJson] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(true))
}

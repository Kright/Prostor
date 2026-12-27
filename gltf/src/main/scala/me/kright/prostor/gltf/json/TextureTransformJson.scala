package me.kright.prostor.gltf.json

import com.github.plokhotnyuk.jsoniter_scala.core.JsonValueCodec
import com.github.plokhotnyuk.jsoniter_scala.macros.{CodecMakerConfig, JsonCodecMaker}
import me.kright.prostor.gltf.json.WholeNumbers.given

import scala.collection.immutable.ArraySeq

/** `KHR_texture_transform` */
final case class TextureTransformJson(offset: Option[ArraySeq[Double]] = None,
                                      rotation: Double = 0,
                                      scale: Option[ArraySeq[Double]] = None,
                                      texCoord: Option[Int] = None)

object TextureTransformJson {
  given JsonValueCodec[TextureTransformJson] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(true))
}

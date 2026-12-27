package me.kright.prostor.gltf.json

import com.github.plokhotnyuk.jsoniter_scala.core.JsonValueCodec
import com.github.plokhotnyuk.jsoniter_scala.macros.{CodecMakerConfig, JsonCodecMaker}
import me.kright.prostor.gltf.json.WholeNumbers.given

/** `EXT_mesh_gpu_instancing` */
final case class InstancingJson(attributes: Map[String, Int] = Map.empty)

object InstancingJson {
  given JsonValueCodec[InstancingJson] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(true))
}

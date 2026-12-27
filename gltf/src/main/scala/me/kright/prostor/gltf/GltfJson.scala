package me.kright.prostor.gltf

import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReaderException, JsonValueCodec, ReaderConfig, readFromArray}
import com.github.plokhotnyuk.jsoniter_scala.macros.JsonCodecMaker
import me.kright.prostor.gltf.json.JsonObject

object GltfJson {
  private val config = ReaderConfig
    .withAppendHexDumpToParseException(false)
    .withMaxCharBufSize(Int.MaxValue - 8) // a whole buffer may lie in one string, the default ends at 4 MB
  private val stringCodec: JsonValueCodec[String] = JsonCodecMaker.make
  private val numberCodec: JsonValueCodec[Double] = JsonCodecMaker.make

  def parse[T](json: Array[Byte], place: GltfPlace)(using JsonValueCodec[T]): T =
    try readFromArray[T](json, config)
    catch case e: JsonReaderException => place.refuse(s"the JSON: ${e.getMessage}", e)

  def extension[T](extensions: JsonObject, name: String, place: GltfPlace)(using JsonValueCodec[T]): Option[T] =
    extensions.get(name).map(parse(_, place / name))

  /** None when it is something else */
  def string(json: Array[Byte]): Option[String] = value(json, stringCodec)

  /** None when it is something else */
  def number(json: Array[Byte]): Option[Double] = value(json, numberCodec)

  private def value[T](json: Array[Byte], codec: JsonValueCodec[T]): Option[T] =
    try Some(readFromArray(json, config)(using codec))
    catch case _: JsonReaderException => None
}

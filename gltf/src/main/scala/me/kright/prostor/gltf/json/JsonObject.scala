package me.kright.prostor.gltf.json

import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonValueCodec, JsonWriter}

import scala.collection.immutable.ArraySeq

/** `extras` and `extensions`: fields whose values stay bytes until somebody knows their type. JSON that is no object has no fields. */
final class JsonObject(val fields: ArraySeq[(name: String, json: Array[Byte])]) {
  def names: ArraySeq[String] = fields.map(_.name)

  def get(name: String): Option[Array[Byte]] = fields.find(_.name == name).map(_.json)
}

object JsonObject {
  val empty: JsonObject = JsonObject(ArraySeq.empty)

  given JsonValueCodec[JsonObject] = new JsonValueCodec[JsonObject] {
    override def nullValue: JsonObject = empty

    override def decodeValue(in: JsonReader, default: JsonObject): JsonObject =
      if (in.isNextToken('{')) {
        fieldsAfterBrace(in)
      } else {
        in.rollbackToken()
        in.skip()
        empty
      }

    override def encodeValue(value: JsonObject, out: JsonWriter): Unit =
      throw UnsupportedOperationException("glTF is only read")
  }

  private def fieldsAfterBrace(in: JsonReader): JsonObject = {
    if (in.isNextToken('}')) return empty

    in.rollbackToken()
    val fields = ArraySeq.newBuilder[(name: String, json: Array[Byte])]
    while ({
      fields += ((name = in.readKeyAsString(), json = in.readRawValAsBytes()))
      in.isNextToken(',')
    }) ()
    if (!in.isCurrentToken('}')) in.objectEndOrCommaError()
    JsonObject(fields.result())
  }
}

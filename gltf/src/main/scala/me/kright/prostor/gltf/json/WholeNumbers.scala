package me.kright.prostor.gltf.json

import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonValueCodec, JsonWriter}

/** The specification lets a whole number be written as `3.0` or `3e0`; the codecs of jsoniter do not. */
object WholeNumbers {
  /** up to it a `Double` holds every whole number */
  private inline val largest = 1L << 53

  given JsonValueCodec[Int] = new JsonValueCodec[Int] {
    override def nullValue: Int = 0
    override def decodeValue(in: JsonReader, default: Int): Int = read(in, Int.MaxValue).toInt
    override def encodeValue(value: Int, out: JsonWriter): Unit = out.writeVal(value)
  }

  given JsonValueCodec[Long] = new JsonValueCodec[Long] {
    override def nullValue: Long = 0
    override def decodeValue(in: JsonReader, default: Long): Long = read(in, largest)
    override def encodeValue(value: Long, out: JsonWriter): Unit = out.writeVal(value)
  }

  private def read(in: JsonReader, limit: Long): Long = {
    val value = in.readDouble()
    if (value != Math.rint(value) || Math.abs(value) > limit) in.decodeError(s"$value is not a whole number up to $limit")
    value.toLong
  }
}

package me.kright.prostor.scenefile

import com.github.plokhotnyuk.jsoniter_scala.core.*
import com.github.plokhotnyuk.jsoniter_scala.macros.{CodecMakerConfig, JsonCodecMaker}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.LinearColor

import java.nio.charset.StandardCharsets.UTF_8
import scala.collection.immutable.SortedMap

/** The fields of a line are those of its class, in their order, of a thing those of [[ThingLine]]; what is as by default is left out. Lengths, angles and all other numbers are written without exponents. */
private object LayoutJson {
  val config: ReaderConfig = ReaderConfig.withAppendHexDumpToParseException(false)

  private given JsonValueCodec[Double] = new JsonValueCodec[Double] {
    override def nullValue: Double = 0

    override def decodeValue(in: JsonReader, default: Double): Double = in.readDouble()

    override def encodeValue(value: Double, out: JsonWriter): Unit = writeNumber(value, out)
  }

  private given JsonValueCodec[Pga3dPoint] = three(Pga3dPoint(_, _, _))(point => (point.x, point.y, point.z))
  private given JsonValueCodec[Pga3dVector] = three(Pga3dVector(_, _, _))(vector => (vector.x, vector.y, vector.z))
  private given JsonValueCodec[LinearColor] = three(LinearColor(_, _, _))(color => (color.r, color.g, color.b))

  private given JsonValueCodec[JsonText] = new JsonValueCodec[JsonText] {
    override def nullValue: JsonText = null.asInstanceOf[JsonText]

    override def decodeValue(in: JsonReader, default: JsonText): JsonText = JsonText(new String(in.readRawValAsBytes(), UTF_8).trim.nn)

    override def encodeValue(value: JsonText, out: JsonWriter): Unit = out.writeRawVal(value.text.getBytes(UTF_8))
  }

  // the macro takes a type with null for one of its own
  private given stringOrNull: JsonValueCodec[String | Null] = orNull[String](using JsonCodecMaker.make)
  private given numberOrNull: JsonValueCodec[Double | Null] = orNull[Double]
  private given colorOrNull: JsonValueCodec[LinearColor | Null] = orNull[LinearColor]
  private given sizeOrNull: JsonValueCodec[Pga3dVector | Null] = orNull[Pga3dVector]
  private given textOrNull: JsonValueCodec[JsonText | Null] = orNull[JsonText]

  private given JsonValueCodec[LayoutMaterial] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(false))
  /** that of the macro takes the last of two that have one name */
  private given JsonValueCodec[SortedMap[String, LayoutMaterial]] = new JsonValueCodec[SortedMap[String, LayoutMaterial]] {
    private val ofValue = summon[JsonValueCodec[LayoutMaterial]]

    override def nullValue: SortedMap[String, LayoutMaterial] = SortedMap.empty

    override def decodeValue(in: JsonReader, default: SortedMap[String, LayoutMaterial]): SortedMap[String, LayoutMaterial] = {
      var materials = nullValue
      eachField(in) { name =>
        if (materials.contains(name)) in.decodeError(s"two materials '$name'")
        materials = materials.updated(name, ofValue.decodeValue(in, ofValue.nullValue))
      }
      materials
    }

    override def encodeValue(value: SortedMap[String, LayoutMaterial], out: JsonWriter): Unit = {
      out.writeObjectStart()
      for ((name, material) <- value) {
        out.writeKey(name)
        ofValue.encodeValue(material, out)
      }
      out.writeObjectEnd()
    }
  }

  private given JsonValueCodec[LayoutLamp] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(false))
  private given lampOrNull: JsonValueCodec[LayoutLamp | Null] = orNull[LayoutLamp]

  private given JsonValueCodec[LayoutSky] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(false).withTransientDefault(false))

  given JsonValueCodec[FirstLine] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(false))
  given JsonValueCodec[SkyLine] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(false))
  given JsonValueCodec[LayoutModel] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(false).withFieldNameMapper { case "name" => "model"; case other => other })
  private given JsonValueCodec[ThingLine] = JsonCodecMaker.make(CodecMakerConfig.withSkipUnexpectedFields(false))
  given JsonValueCodec[LayoutThing] = new JsonValueCodec[LayoutThing] {
    private val ofLine = summon[JsonValueCodec[ThingLine]]

    override def nullValue: LayoutThing = null.asInstanceOf[LayoutThing]

    override def decodeValue(in: JsonReader, default: LayoutThing): LayoutThing = ofLine.decodeValue(in, ofLine.nullValue).toThing

    override def encodeValue(value: LayoutThing, out: JsonWriter): Unit = ofLine.encodeValue(ThingLine.of(value), out)
  }

  def read[T: JsonValueCodec](line: String): T = readFromString(line, config)

  def write[T: JsonValueCodec](value: T): String = writeToString(value)

  /** @param read is given the name of each field and takes its value */
  def eachField(in: JsonReader)(read: String => Unit): Unit = {
    if (!in.isNextToken('{')) in.decodeError("an object is expected, {…},")
    if (!in.isNextToken('}')) {
      in.rollbackToken()
      while ({
        read(in.readKeyAsString())
        in.isNextToken(',')
      }) ()
      if (!in.isCurrentToken('}')) in.objectEndOrCommaError()
    }
  }

  private def orNull[T](using codec: JsonValueCodec[T]): JsonValueCodec[T | Null] = new JsonValueCodec[T | Null] {
    override def nullValue: T | Null = null

    override def decodeValue(in: JsonReader, default: T | Null): T | Null = codec.decodeValue(in, codec.nullValue)

    override def encodeValue(value: T | Null, out: JsonWriter): Unit = codec.encodeValue(value.nn, out)
  }

  private def three[T](make: (Double, Double, Double) => T)(numbers: T => (Double, Double, Double)): JsonValueCodec[T] = new JsonValueCodec[T] {
    override def nullValue: T = null.asInstanceOf[T]

    override def decodeValue(in: JsonReader, default: T): T = {
      if (!in.isNextToken('[')) in.decodeError("three numbers are expected, [1,2,3],")
      val x = in.readDouble()
      requireNext(in, ',')
      val y = in.readDouble()
      requireNext(in, ',')
      val z = in.readDouble()
      requireNext(in, ']')
      make(x, y, z)
    }

    override def encodeValue(value: T, out: JsonWriter): Unit = {
      val (x, y, z) = numbers(value)
      out.writeArrayStart()
      writeNumber(x, out)
      writeNumber(y, out)
      writeNumber(z, out)
      out.writeArrayEnd()
    }
  }

  private def requireNext(in: JsonReader, token: Byte): Unit = if (!in.isNextToken(token)) in.decodeError("three numbers are expected, [1,2,3],")

  private def writeNumber(value: Double, out: JsonWriter): Unit = {
    val whole = value.toLong
    if (whole == value) out.writeVal(whole)
    else out.writeRawVal(java.math.BigDecimal.valueOf(value).stripTrailingZeros.toPlainString.getBytes(UTF_8))
  }
}

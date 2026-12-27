package me.kright.prostor.remote

import com.github.plokhotnyuk.jsoniter_scala.core.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Any value of JSON. */
private[remote] enum Json derives CanEqual {
  case Empty
  case Flag(value: Boolean)
  case Number(value: Double)
  case Text(value: String)
  case Items(values: ArraySeq[Json])
  case Fields(values: ArraySeq[(String, Json)])

  /** the last of this name; null if it has none */
  def get(name: String): Json | Null = this match {
    case Fields(values) =>
      val at = values.lastIndexWhere(_._1 == name)
      if (at < 0) null else values(at)._2
    case _ => null
  }

  /** null if there is no such text */
  def text(name: String): String | Null = get(name) match {
    case Text(value) => value
    case _ => null
  }

  def bytes: Array[Byte] = writeToArray(this)(using Json.codec)

  override def toString: String = writeToString(this)(using Json.codec)
}


private[remote] object Json {
  /** where there may be none too */
  given CanEqual[Json | Null, Json | Null] = CanEqual.derived

  /** a reader calls itself for what lies inside, and a stack has an end */
  private inline val mostDeep = 32
  /** whole numbers below it are exact */
  private inline val wholeBelow = 9007199254740992.0

  def of(fields: (String, Json)*): Json = Fields(ArraySeq.from(fields))

  def texts(values: Iterable[String]): Json = Items(values.iterator.map(Text(_)).to(ArraySeq))

  /** @throws JsonReaderException for what is no JSON, or lies too deep */
  def parse(bytes: Array[Byte]): Json = readFromArray(bytes, ReaderConfig.withAppendHexDumpToParseException(false))(using codec)

  private val codec: JsonValueCodec[Json] = new JsonValueCodec[Json] {
    override def nullValue: Json = Empty

    override def decodeValue(in: JsonReader, default: Json): Json = read(in, depth = 0)

    override def encodeValue(value: Json, out: JsonWriter): Unit = write(value, out)
  }

  private def read(in: JsonReader, depth: Int): Json = {
    if (depth > mostDeep) in.decodeError(s"more than $mostDeep values lie one in another")
    in.nextToken() match {
      case '"' =>
        in.rollbackToken()
        Text(in.readString(""))
      case 't' | 'f' =>
        in.rollbackToken()
        Flag(in.readBoolean())
      case 'n' => in.readNullOrError(Empty, "null is expected")
      case '[' => Items(all(in, ']')(read(in, depth + 1)))
      case '{' => Fields(all(in, '}')((in.readKeyAsString(), read(in, depth + 1))))
      case _ =>
        in.rollbackToken()
        Number(in.readDouble())
    }
  }

  /** what stands between commas up to `end` */
  private def all[T](in: JsonReader, end: Byte)(readOne: => T): ArraySeq[T] = {
    val found = ArrayBuffer[T]()
    if (!in.isNextToken(end)) {
      in.rollbackToken()
      found += readOne
      while (in.isNextToken(',')) found += readOne
      if (!in.isCurrentToken(end)) in.decodeError(s"a comma or ${end.toChar} is expected")
    }
    ArraySeq.untagged.from(found)
  }

  private def write(value: Json, out: JsonWriter): Unit = value match {
    case Empty => out.writeNull()
    case Flag(value) => out.writeVal(value)
    case Number(value) => if (value == Math.rint(value) && Math.abs(value) < wholeBelow) out.writeVal(value.toLong) else out.writeVal(value)
    case Text(value) => out.writeVal(value)
    case Items(values) =>
      out.writeArrayStart()
      values.foreach(write(_, out))
      out.writeArrayEnd()
    case Fields(values) =>
      out.writeObjectStart()
      for ((name, inside) <- values) {
        out.writeKey(name)
        write(inside, out)
      }
      out.writeObjectEnd()
  }
}

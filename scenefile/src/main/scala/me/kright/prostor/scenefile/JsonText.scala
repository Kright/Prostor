package me.kright.prostor.scenefile

import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonReaderException, JsonValueCodec, JsonWriter, readFromStringReentrant}

/** Any JSON to the letter, on one line; a program reads it by whatever it reads JSON with. */
final case class JsonText(text: String) derives CanEqual {
  if (text.exists(c => c == '\n' || c == '\r')) throw new IllegalArgumentException(s"JSON in a line of a layout has no line breaks: $text")
  // it may be made while a line is read, by the reader of the same thread
  try readFromStringReentrant(text, LayoutJson.config)(using JsonText.check) catch {
    case e: JsonReaderException => throw new IllegalArgumentException(s"${LayoutLine.problemOf(e, text)} of the JSON: $text", e)
  }

  override def toString: String = text
}


object JsonText {
  given CanEqual[JsonText | Null, Null] = CanEqual.derived

  private inline val deepest = 200

  /** jsoniter skips what is in brackets without a look at it */
  private val check: JsonValueCodec[Unit] = new JsonValueCodec[Unit] {
    override def nullValue: Unit = ()

    override def decodeValue(in: JsonReader, default: Unit): Unit = checkValue(in, depth = 0)

    override def encodeValue(value: Unit, out: JsonWriter): Unit = throw new UnsupportedOperationException("it is only read")
  }

  private def checkValue(in: JsonReader, depth: Int): Unit = {
    if (depth > deepest) in.decodeError(s"brackets within brackets, more than $deepest")
    val first = in.nextToken()
    if (first == '{') {
      in.rollbackToken()
      LayoutJson.eachField(in)(_ => checkValue(in, depth + 1))
    } else if (first == '[') {
      if (!in.isNextToken(']')) {
        in.rollbackToken()
        while ({
          checkValue(in, depth + 1)
          in.isNextToken(',')
        }) ()
        if (!in.isCurrentToken(']')) in.arrayEndOrCommaError()
      }
    } else {
      in.rollbackToken()
      if (first == '"') in.readString("")
      else if (first == 't' || first == 'f') in.readBoolean()
      else if (first == 'n') in.skip()
      else in.readDouble()
    }
  }
}

package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray

import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import java.util.HexFormat
import scala.collection.immutable.ArraySeq

/** Values of a region as words, the same words for the same values in every run: for keys. */
object PlainData {
  def hash(text: String): String = {
    val digest = MessageDigest.getInstance("SHA-1").nn
    digest.update(text.getBytes(UTF_8))
    HexFormat.of.nn.formatHex(digest.digest).nn
  }

  /** @param otherwise for values that this does not know, wherever in the value they are */
  def text(value: Any)(otherwise: PartialFunction[Any, String] = PartialFunction.empty): String = {
    def of(value: Any): String = value match {
      case one if otherwise.isDefinedAt(one) => otherwise(one)
      case line: GroundLine => of(line.points)
      case shape: GroundShape => s"${of(shape.outline)} ${shape.holes.map(of).mkString("; ")}"
      case points: FlatArray[?] => points.array.mkString(" ")
      case numbers: Array[Long] => numbers.mkString(" ")
      case many: ArraySeq[?] => many.map(of).mkString(", ")
      case many: Map[?, ?] => many.map((key, value) => s"$key: ${of(value)}").toVector.sorted.mkString(", ")
      case data: Product if data.productArity > 0 => data.productIterator.map(of).mkString(s"${data.productPrefix}(", ", ", ")")
      case plain =>
        val text = String.valueOf(plain).nn
        if (text.matches(".*@[0-9a-f]+")) throw new IllegalArgumentException(s"$text is another one in every run")
        text
    }

    of(value)
  }
}

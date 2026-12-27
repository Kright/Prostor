package me.kright.prostor.scenefile

import com.github.plokhotnyuk.jsoniter_scala.core.JsonReaderException

import java.nio.charset.StandardCharsets.UTF_8

/** What has a line of its own in the file of a [[Layout]]. */
trait LayoutLine {
  private var known: String | Null = null

  /** To the letter as it was read; of what was made or changed by a program, as it will be written. */
  final def line: String = {
    var text = known
    if (text == null) {
      text = write
      known = text
    }
    text
  }

  protected def write: String

  private[scenefile] def readFrom(line: String): this.type = {
    known = line
    this
  }
}


private object LayoutLine {
  private val offset = """, offset: 0x([0-9a-f]+)""".r

  /** what jsoniter says, with a place that a person can find */
  def problemOf(e: JsonReaderException, text: String): String = {
    val told = String.valueOf(e.getMessage)
    offset.findFirstMatchIn(told) match {
      case Some(found) =>
        val bytes = text.getBytes(UTF_8)
        val before = new String(bytes, 0, Math.min(Integer.parseInt(found.group(1), 16), bytes.length), UTF_8)
        s"${told.substring(0, found.start)} at the letter ${before.length + 1}"
      case None => told
    }
  }
}

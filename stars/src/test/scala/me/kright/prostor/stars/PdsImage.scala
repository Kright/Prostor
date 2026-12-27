package me.kright.prostor.stars

import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.nio.{ByteBuffer, ByteOrder}
import scala.util.Using

/** A picture of the Planetary Data System of 32-bit numbers: a label of one row in length, then the rows. */
final class PdsImage(file: Path) {
  private val label: String = Using.resource(FileChannel.open(file)) { channel =>
    val bytes = ByteBuffer.allocate(8000)
    channel.read(bytes)
    new String(bytes.array(), 0, bytes.position(), StandardCharsets.ISO_8859_1)
  }

  require(word("SAMPLE_TYPE") == "PC_REAL" && word("LABEL_RECORDS") == "1", s"$file is written in another way")

  val rows: Int = number("LINES").toInt
  val columns: Int = number("LINE_SAMPLES").toInt

  /** by the label */
  def number(name: String): Double = word(name).toDouble

  /** What was not seen is a huge number below zero. */
  def foreachRow(action: (row: Int, values: Array[Float]) => Unit): Unit = Using.resource(FileChannel.open(file)) { channel =>
    val bytes = ByteBuffer.allocateDirect(columns * 4).order(ByteOrder.LITTLE_ENDIAN)
    val values = new Array[Float](columns)
    for (row <- 0 until rows) {
      bytes.clear()
      while (bytes.hasRemaining) if (channel.read(bytes, (row + 1L) * columns * 4 + bytes.position()) < 0) throw new IllegalStateException(s"$file ends too early")
      bytes.flip()
      bytes.asFloatBuffer().get(values)
      action(row, values)
    }
  }

  private def word(name: String): String =
    s"(?m)^\\s*$name\\s*= *(\\S+)".r.findFirstMatchIn(label).getOrElse(throw new IllegalArgumentException(s"$file has no $name")).group(1).nn
}

package me.kright.prostor.text

import java.util.stream.IntStream

/** All letters of a font in one picture of a byte a texel. Made by several threads, 0.7 ms a letter. */
private[text] final class LetterSheet(font: TextFont) {
  private val fields: Array[LetterField] = new Array[LetterField](font.letterCount)
  IntStream.range(0, font.letterCount).nn.parallel().nn.forEach(i => fields(i) = font.fieldOf(i))

  /** x and y of each */
  private val places = new Array[Int](2 * font.letterCount)
  val height: Int = place()
  val texels: Array[Byte] = new Array[Byte](LetterSheet.width * height)
  for (i <- fields.indices; row <- 0 until height(i)) {
    System.arraycopy(fields(i).texels, row * width(i), texels, (y(i) + row) * LetterSheet.width + x(i), width(i))
  }

  def x(index: Int): Int = places(2 * index)
  def y(index: Int): Int = places(2 * index + 1)
  def width(index: Int): Int = fields(index).width
  def height(index: Int): Int = fields(index).height
  def left(index: Int): Int = fields(index).left
  def top(index: Int): Int = fields(index).top

  /** in rows, the highest letters first; @return where they end */
  private def place(): Int = {
    var x, y, high = 0
    for (i <- fields.indices.sortBy(-fields(_).height)) {
      if (x + fields(i).width > LetterSheet.width) {
        x = 0
        y += high
        high = 0
      }
      places(2 * i) = x
      places(2 * i + 1) = y
      x += fields(i).width
      high = Math.max(high, fields(i).height)
    }
    Math.max(y + high, 1)
  }
}


private[text] object LetterSheet {
  inline val width = 1024
}

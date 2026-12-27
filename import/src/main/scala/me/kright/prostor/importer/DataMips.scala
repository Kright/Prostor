package me.kright.prostor.importer

/** Four numbers a texel, averaged as they are. */
final class DataMips(pixels: Pixels) extends MipSource {
  def width: Int = pixels.width

  def height: Int = pixels.height

  def read(y: Int, row: Array[Float]): Unit = pixels.readRow(y, row)

  def write(means: Array[Float], levelIndex: Int, level: Pixels, y: Int): Unit = level.writeRow(y, means)
}

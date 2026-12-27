package me.kright.prostor.importer

/**
 * What the texels of an image mean: it turns them into numbers whose mean makes sense, 4 `Float` a texel, and means back into texels.
 * Holds rows of scratch, so one thread at a time.
 */
trait MipSource {
  def width: Int

  def height: Int

  /** @param row filled with the numbers of row `y` of the image */
  def read(y: Int, row: Array[Float]): Unit

  /** @param means over the texels of the image under each texel of row `y` of `level`, which is written */
  def write(means: Array[Float], levelIndex: Int, level: Pixels, y: Int): Unit
}

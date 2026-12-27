package me.kright.prostor.vulkan

/** The pixels of a picture, row by row from the top, each made when it is asked for: a picture of three displays has 11 million. */
final class PixelPlaces(width: Int, height: Int) extends IndexedSeq[(x: Int, y: Int)] {
  override def length: Int = width * height

  override def apply(i: Int): (x: Int, y: Int) = (i % width, i / width)
}

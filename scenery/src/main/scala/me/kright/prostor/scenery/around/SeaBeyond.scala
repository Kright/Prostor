package me.kright.prostor.scenery.around

import me.kright.prostor.model.WorldCell
import me.kright.prostor.region.GroundShape
import org.locationtech.jts.geom.Envelope

import scala.collection.immutable.ArraySeq

/** Beyond a rectangle of which one knows where the sea is: from its border the sea goes on straight away from it, round a corner too, as far as one sees.
 *
 * @param step  metres from point to point along the border
 * @param isSea asked for points of the border */
final class SeaBeyond(west: Double, north: Double, east: Double, south: Double, step: Double)(isSea: (Double, Double) => Boolean) {
  val shapes: ArraySeq[GroundShape] = {
    import SeaBeyond.far

    val found = ArraySeq.newBuilder[GroundShape]

    /** @param add from and to, in metres along a side */
    def runs(length: Double, isWet: Double => Boolean)(add: (Double, Double) => Unit): Unit = {
      val count = Math.ceil(length / step - 1e-9).toInt
      var first = -1
      for (i <- 0 to count + 1) {
        val wet = i <= count && isWet(Math.min(i * step, length))
        if (wet && first < 0) first = i
        if (!wet && first >= 0) {
          add(if (first == 0) -far else (first - 0.5) * step, if (i > count) length + far else (i - 0.5) * step)
          first = -1
        }
      }
    }

    val (width, depth) = (east - west, south - north)
    for ((x, from, to) <- ArraySeq((west, west - far, west), (east, east, east + far)))
      runs(depth, along => isSea(x, north + along))((first, last) => found += GroundShape.rectangle(from, north + Math.max(first, 0), to, north + Math.min(last, depth)))
    for ((z, from, to) <- ArraySeq((north, north - far, north), (south, south, south + far)))
      runs(width, along => isSea(west + along, z))((first, last) => found += GroundShape.rectangle(west + first, from, west + last, to))
    found.result()
  }

  private val rectangles = shapes.map(_.toJts.getEnvelopeInternal.nn)

  /** its border too, or the water would rise to the land there */
  def contains(x: Double, z: Double): Boolean = rectangles.exists(_.covers(x, z))

  def contains(square: WorldCell): Boolean = rectangles.exists(_.covers(SeaBeyond.boxOf(square.west, square.north, square.side)))

  def within(x: Double, z: Double, side: Double): ArraySeq[GroundShape] = {
    val square = SeaBeyond.boxOf(x, z, side)
    for ((shape, rectangle) <- shapes.lazyZip(rectangles).to(ArraySeq) if rectangle.intersects(square)) yield shape
  }
}


private object SeaBeyond {
  /** metres */
  val far = 80_000.0

  def boxOf(x: Double, z: Double, side: Double): Envelope = new Envelope(x, x + side, z, z + side)
}

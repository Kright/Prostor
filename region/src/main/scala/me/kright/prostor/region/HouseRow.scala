package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import org.locationtech.jts.geom.Geometry
import org.locationtech.jts.operation.overlayng.OverlayNGRobust

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Takes apart what is told as one outline, though it is a row of houses side by side, or a block of them around a court. */
object HouseRow {
  /** Cut from the street to the yard, square to the front; the corners stay whole. The same shape alone if nothing could be cut.
   *
   * @param front of a house, metres, by any number of it: the lengths that are asked for, one after another
   * @param depth of a house at most: where the yard is farther nothing is cut */
  def of(shape: GroundShape, front: Int => Double, depth: Double = 24): ArraySeq[GroundShape] = {
    val rings = shape.rings
    val cuts = ArrayBuffer[(from: GroundPoint, to: GroundPoint)]()
    var asked = 0

    def next(): Double = {
      asked += 1
      front(asked)
    }

    val outline = shape.outline
    for (i <- FastRange(outline.size)) {
      val (start, end) = (outline(i), outline((i + 1) % outline.size))
      val length = (end - start).length
      if (length > 1) {
        val along = (end - start) * (1 / length)
        var at = next()
        while (length - at > least) {
          val from = start + along * at
          val to = across(rings, from, along.right * -1, depth)
          if (to != null && cuts.forall(cut => isApart(cut, from, to))) cuts += ((from, to))
          at += next()
        }
      }
    }
    if (cuts.isEmpty) return ArraySeq(shape)

    val lines = cuts.map { cut =>
      val over = (cut.to - cut.from) * (0.02 / (cut.to - cut.from).length)
      new GroundLine(FlatArray(cut.from - over, cut.to + over)).toJts
    }
    val all: ArraySeq[Geometry] = shape.toJts.getBoundary.nn +: lines.to(ArraySeq)
    val made = Jts.faces(OverlayNGRobust.union(Jts.factory.createGeometryCollection(all.toArray)).nn).filter { face =>
      val inside = face.toJts.getInteriorPoint.nn
      shape.contains(inside.getX, inside.getY)
    }
    if (Math.abs(made.map(_.area).sum - shape.area) > 0.01 * shape.area || made.exists(_.area < 20)) ArraySeq(shape) else made
  }

  /** a house is not narrower */
  private val least = 7.0

  /** the wall on the other side, null if it is too far, or looks elsewhere, or has a corner there */
  private def across(rings: ArraySeq[FlatArray[GroundPoint]], from: GroundPoint, way: GroundPoint, depth: Double): GroundPoint | Null = {
    var nearest = depth
    var isGood = false
    for (ring <- rings; i <- FastRange(ring.size)) {
      val (a, b) = (ring(i), ring((i + 1) % ring.size))
      val side = b - a
      val turn = way.cross(side)
      if (Math.abs(turn) > 1e-9) {
        val off = a - from
        val distance = off.cross(side) / turn
        val share = off.cross(way) / turn
        if (distance > 0.5 && distance < nearest && share >= 0 && share <= 1) {
          nearest = distance
          val length = side.length
          isGood = distance > 5 && Math.abs(turn) > 0.8 * length && Math.min(share, 1 - share) * length > 1.5
        }
      }
    }
    if (isGood) from + way * nearest else null
  }

  private def isApart(cut: (from: GroundPoint, to: GroundPoint), from: GroundPoint, to: GroundPoint): Boolean = {
    val (own, other) = (to - from, cut.to - cut.from)
    val isCrossed = other.cross(from - cut.from) * other.cross(to - cut.from) < 0 && own.cross(cut.from - from) * own.cross(cut.to - from) < 0
    !isCrossed && ArraySeq(from, to).forall(end => (end - cut.from).length > least && (end - cut.to).length > least)
  }
}

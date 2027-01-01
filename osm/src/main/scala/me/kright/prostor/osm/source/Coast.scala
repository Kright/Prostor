package me.kright.prostor.osm.source

import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*
import org.locationtech.jts.algorithm.Distance
import org.locationtech.jts.geom.Envelope
import org.locationtech.jts.operation.overlayng.{OverlayNG, OverlayNGRobust}

import scala.collection.immutable.ArraySeq

/** The sea is no area of a map: `natural=coastline` has land to its left and water to its right. A box without a line of the coast is taken for land: whether it lies in the open sea is told by the heights. */
private[osm] object Coast {
  /** `natural` of the areas made here */
  val tag = "sea"
  val tags: Map[String, String] = Map("natural" -> tag)

  /** metres; some steps of [[Jts.steps]] */
  private val near = 0.01

  def isCoast(tags: Map[String, String]): Boolean = tags.get("natural").contains("coastline")

  def areas(coasts: ArraySeq[MapLine], box: GroundShape): ArraySeq[MapArea] =
    if (coasts.isEmpty) ArraySeq.empty else {
      val shapes = seaBeside(coasts, box)
      val whole = shapes.map(_.area).sum
      shapes.map(MapArea(coasts(0).id, _, whole, tags))
    }

  /** all of a box, by no thing of the map */
  def sea(box: GroundShape): MapArea = MapArea(OsmId(OsmKind.Way, 0), box, box.area, tags)

  private def seaBeside(coasts: ArraySeq[MapLine], box: GroundShape): ArraySeq[GroundShape] = {
    val lines = Jts.factory.createMultiLineString(coasts.map(_.line.toJts).toArray).nn
    val within = Jts.overlay(lines, box.toJts, OverlayNG.INTERSECTION)
    val noded = OverlayNGRobust.overlay(within, box.toJts.getBoundary, OverlayNG.UNION).nn
    val pieces = new PlaceIndex(for (coast <- coasts; i <- 0 until coast.line.points.size - 1) yield (coast.line.points(i), coast.line.points(i + 1)))(Jts.box(_, _))
    Jts.faces(noded).filter(isSea(_, pieces))
  }

  /** A face lies to the left of who goes along its rings, outline and holes alike: it is land where the coast goes the same way, sea where it comes from the other side.
   *
   * @param coast pieces of it, from a point to the next; those that the box has cut are longer than the side of a face */
  private def isSea(face: GroundShape, coast: PlaceIndex[(GroundPoint, GroundPoint)]): Boolean = {
    var balance = 0.0
    for (ring <- face.holes :+ face.outline; i <- 0 until ring.size) {
      val (from, to) = (ring(i), ring((i + 1) % ring.size))
      val way = to - from
      val middle = Jts.coordinate((from + to) * 0.5)
      val near = new Envelope(middle)
      near.expandBy(Coast.near)
      for ((first, last) <- coast.near(near) if Distance.pointToSegment(middle, Jts.coordinate(first), Jts.coordinate(last)) < Coast.near) {
        val along = last - first
        balance -= Math.signum(along.x * way.x + along.z * way.z) * way.length
      }
    }
    balance > 0
  }
}

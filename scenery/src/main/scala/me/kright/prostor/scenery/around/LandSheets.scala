package me.kright.prostor.scenery.around

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.surface.Sheet
import me.kright.prostor.region.{GroundShape, Jts}
import org.locationtech.jts.geom.{Coordinate, Geometry}
import org.locationtech.jts.operation.overlayng.OverlayNG
import org.locationtech.jts.triangulate.polygon.ConstrainedDelaunayTriangulator
import org.locationtech.jts.triangulate.tri.Tri

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.jdk.CollectionConverters.*

/** The water of a square of the land around. */
object LandSheets {
  /** all waters of a square as one, cut at its border */
  def waterIn(land: LandAround, x: Double, z: Double, side: Double): Geometry = {
    val square = GroundShape.rectangle(x, z, x + side, z + side).toJts
    val none: Geometry = Jts.factory.createPolygon().nn
    land.waters(x, z, side).map(shape => Jts.overlay(shape.toJts, square, OverlayNG.INTERSECTION)).filterNot(_.isEmpty).foldLeft(none)((all, one) => if (all.isEmpty) one else Jts.overlay(all, one, OverlayNG.UNION))
  }

  /** @param x and z of the middle of the square */
  def sheet(water: Geometry, land: LandAround, x: Double, z: Double): Sheet = {
    val sheet = new Sheet(x, z)
    for (piece <- GroundShape.of(water)) {
      val numbers = mutable.HashMap[(Double, Double), Int]()
      for (triangle <- new ConstrainedDelaunayTriangulator(piece.toJts).getTriangles.nn.asScala) {
        val corners = turned(triangle).map(at => numbers.getOrElseUpdate((at.x, at.y), sheet.vertex(at.x, land.water(at.x, at.y), at.y, up, 0, 0, LinearColor.white)))
        sheet.triangle(corners(0), corners(1), corners(2))
      }
    }
    sheet
  }

  /** Its corners counterclockwise as seen from above. With y to the north that is clockwise, for our z goes south. */
  def turned(triangle: Tri): ArraySeq[Coordinate] = {
    val (a, b, c) = (triangle.getCoordinate(0).nn, triangle.getCoordinate(1).nn, triangle.getCoordinate(2).nn)
    if ((b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x) < 0) ArraySeq(a, b, c) else ArraySeq(a, c, b)
  }

  private val up = Pga3dVector(0, 1, 0)
}

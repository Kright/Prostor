package me.kright.prostor.model

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** What [[SolidMesh.loft]] makes. Outlines may go either way around: outwards is where the volume is positive. */
private[model] final class LoftBuilder(name: String, outlines: ArraySeq[ArraySeq[Pga3dPoint]], isRing: Boolean) {
  private val sides = outlines(0).size
  /** of a ring the first outline stands at the end once more, as the first point of each does: uv do not go back there */
  private val rows = outlines.size + (if (isRing) 1 else 0)
  private val places = ArrayBuffer[Pga3dPoint]()
  private val normals = ArrayBuffer[Pga3dVector]()
  private val uvs = ArrayBuffer[Uv]()
  private val triangles = ArrayBuffer[Int]()

  def mesh(using Arena): Mesh = {
    addSkin()
    if (!isRing) {
      addEnd(outlines(0).reverse)
      addEnd(outlines.last)
    }
    val isInsideOut = volume < 0
    if (isInsideOut) for (i <- triangles.indices by 3) {
      val kept = triangles(i + 1)
      triangles(i + 1) = triangles(i + 2)
      triangles(i + 2) = kept
    }
    Mesh(name, FlatArray.from(places), triangles.toArray, FlatArray.from(uvs), FlatArray.from(if (isInsideOut) normals.map(-_) else normals))
  }

  private def at(row: Int, side: Int): Pga3dPoint = outlines(row % outlines.size)(side % sides)

  private def addSkin(): Unit = {
    val around = outlines.maxBy(lengthOf)
    val us = (0 until sides).scanLeft(0.0)((u, side) => u + (around((side + 1) % sides) - around(side)).norm)
    var v = 0.0
    for (row <- FastRange(rows)) {
      if (row > 0) v += (0 until sides).map(side => (at(row, side) - at(row - 1, side)).norm).sum / sides
      val ofSides = (0 until sides).map(normalAt(row, _))
      val ofPlaces = if (SolidMesh.isPoint(outlines(row % outlines.size))) ofSides.map(_ => sum(ofSides)) else ofSides
      for (side <- FastRange(sides + 1)) {
        places += at(row, side)
        normals += ofPlaces(side % sides)
        uvs += Uv(us(side), v)
      }
    }
    for (row <- FastRange(rows - 1); side <- FastRange(sides)) {
      val here = row * (sides + 1) + side
      val next = here + sides + 1
      addTriangle(here, here + 1, next + 1)
      addTriangle(here, next + 1, next)
    }
  }

  /** the sum of the four faces around it by their areas: one of no area, between points or outlines given twice, says nothing, so there the light breaks */
  private def normalAt(row: Int, side: Int): Pga3dVector = {
    def face(row: Int, side: Int): Pga3dVector = {
      if (!isRing && (row < 0 || row > rows - 2)) Pga3dVector.zero
      else {
        val (from, left) = (Math.floorMod(row, outlines.size), Math.floorMod(side, sides))
        Pga3dVector.crossRightHanded(at(from + 1, left + 1) - at(from, left), at(from + 1, left) - at(from, left + 1))
      }
    }

    sum(Seq(face(row, side), face(row, side - 1), face(row - 1, side), face(row - 1, side - 1)))
  }

  private def addEnd(outline: ArraySeq[Pga3dPoint]): Unit = {
    val corners = outline.indices.filter(i => outline(i) != outline((i + 1) % sides)).map(outline).to(ArraySeq)
    if (corners.size > 2) {
      val first = places.size
      val fan = SolidMesh.fan(corners.size)
      val outwards = sum(fan.toSeq.map(t => Pga3dVector.crossRightHanded(corners(t(1)) - corners(0), corners(t(2)) - corners(0)))).normalizedByNorm
      places ++= corners
      normals ++= corners.map(_ => outwards)
      uvs ++= SolidMesh.inMetres(corners, outwards)
      for (triangle <- fan) triangles ++= triangle.map(first + _)
    }
  }

  private def addTriangle(a: Int, b: Int, c: Int): Unit =
    if (places(a) != places(b) && places(b) != places(c) && places(c) != places(a)) triangles ++= Seq(a, b, c)

  /** six times that, by the theorem of Gauss */
  private def volume: Double = triangles.grouped(3).map { corners =>
    val (a, b, c) = (places(corners(0)) - places(0), places(corners(1)) - places(0), places(corners(2)) - places(0))
    Pga3dVector.crossRightHanded(a, b).antiDotI(c)
  }.sum

  private def lengthOf(outline: ArraySeq[Pga3dPoint]): Double = outline.indices.map(i => (outline((i + 1) % sides) - outline(i)).norm).sum

  private def sum(vectors: Seq[Pga3dVector]): Pga3dVector = vectors.foldLeft(Pga3dVector.zero)(_ + _)
}

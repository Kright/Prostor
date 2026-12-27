package me.kright.prostor.importer.leaves

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.LoosePieces

/**
 * Which triangles of a mesh are leaves: many small loose pieces, each nearly flat, that look all ways and make up most of the surface. Twigs are
 * tubes, not flat; slats, tiles, windows of a house look along three axes at most. A meadow, a hedge or a wood of cards in one mesh is no crown: its cards
 * hide nothing of each other, and each that is left out is missed.
 */
final class LeafFinder(shown: ShownTriangles) {
  private val pieces = LoosePieces(shown.mesh, shown.indices)
  private val facings = shown.triangles.toArray.map(t => Pga3dVector.crossRightHanded(t.ab, t.ac) * 0.5)
  private val areas = new Array[Double](pieces.count)
  // the longest along x, y or z
  private val sizes = new Array[Double](pieces.count)
  // along the largest triangle of the piece
  private val axes = FlatArray[Pga3dVector](pieces.count)
  private val isLeaf: Array[Boolean] = findLeaves()

  val areThere: Boolean = isLeaf.count(identity) >= LeafFinder.fewestLeaves && areaOf(_ => true) > shown.area / 2 && !areSpread && lookAllWays

  def holds(triangle: Int): Boolean = areThere && isLeaf(pieces.ofTriangle(triangle))

  private def findLeaves(): Array[Boolean] = {
    val largest = new Array[Double](pieces.count)
    val low = Array.fill(3 * pieces.count)(Double.PositiveInfinity)
    val high = Array.fill(3 * pieces.count)(Double.NegativeInfinity)

    def widen(piece: Int, corner: Pga3dPoint): Unit = {
      low(3 * piece) = Math.min(low(3 * piece), corner.x)
      low(3 * piece + 1) = Math.min(low(3 * piece + 1), corner.y)
      low(3 * piece + 2) = Math.min(low(3 * piece + 2), corner.z)
      high(3 * piece) = Math.max(high(3 * piece), corner.x)
      high(3 * piece + 1) = Math.max(high(3 * piece + 1), corner.y)
      high(3 * piece + 2) = Math.max(high(3 * piece + 2), corner.z)
    }

    for (triangle <- facings.indices) {
      val piece = pieces.ofTriangle(triangle)
      val area = facings(triangle).norm
      areas(piece) += area
      if (area > largest(piece)) {
        largest(piece) = area
        axes(piece) = facings(triangle) / area
      }
      val corners = shown.triangles(triangle)
      widen(piece, corners.a)
      widen(piece, corners.b)
      widen(piece, corners.c)
    }

    val alongAxis = new Array[Double](pieces.count)
    for (triangle <- facings.indices) {
      val piece = pieces.ofTriangle(triangle)
      alongAxis(piece) += Math.abs(facings(triangle).antiDotI(axes(piece)))
    }

    val largestSize = LeafFinder.largestSizeToRadius * shown.mesh.sphere.r
    Array.tabulate(pieces.count) { piece =>
      sizes(piece) = Math.max(high(3 * piece) - low(3 * piece), Math.max(high(3 * piece + 1) - low(3 * piece + 1), high(3 * piece + 2) - low(3 * piece + 2)))
      areas(piece) > 0.0 && alongAxis(piece) >= LeafFinder.leastFlatness * areas(piece) && sizes(piece) <= largestSize
    }
  }

  private def areaOf(isCounted: Int => Boolean): Double = {
    var sum = 0.0
    for (piece <- FastRange(pieces.count)) {
      if (isLeaf(piece) && isCounted(piece)) sum += areas(piece)
    }
    sum
  }

  /** small to the whole, which is flat, and side by side they would not cover it */
  private def areSpread: Boolean = {
    val (radius, half) = (shown.mesh.sphere.r, shown.mesh.box.halfSize)
    var size = 0.0
    for (piece <- FastRange(pieces.count)) {
      if (isLeaf(piece)) size += sizes(piece) * areas(piece)
    }
    val area = areaOf(_ => true)
    Math.min(half.x, Math.min(half.y, half.z)) < LeafFinder.largestHeightToSide * Math.max(half.x, Math.max(half.y, half.z)) &&
      area < Math.PI * radius * radius && size < LeafFinder.largestCardToRadius * radius * area
  }

  private def lookAllWays: Boolean = {
    val isAside = isLeaf.clone
    for (_ <- 0 until 3) {
      var widest = -1
      for (piece <- FastRange(pieces.count)) {
        if (isAside(piece) && (widest < 0 || areas(piece) > areas(widest))) widest = piece
      }
      if (widest >= 0) {
        val axis = axes(widest)
        for (piece <- FastRange(pieces.count)) {
          if (Math.abs(axes(piece).antiDotI(axis)) > LeafFinder.cosOfOneWay) isAside(piece) = false
        }
      }
    }
    areaOf(isAside(_)) > LeafFinder.leastShareAside * areaOf(_ => true)
  }
}

object LeafFinder {
  inline val fewestLeaves = 32
  /** along x, y or z */
  inline val largestSizeToRadius = 1.0

  /** 1 for a flat piece, 0.64 for a round tube */
  inline val leastFlatness = 0.75
  // 15°
  private inline val cosOfOneWay = 0.966
  private inline val leastShareAside = 0.2
  // meadows and hedges of a track have 0.01 to 0.17, a crown 0.5 or more
  private inline val largestHeightToSide = 0.3
  // tufts of 1 m over 40 m and more; blades of a lawn of 2 m have 0.2
  private inline val largestCardToRadius = 0.05
}

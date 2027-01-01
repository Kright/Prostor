package me.kright.prostor.region.surface

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.{BridgeDeck, GroundCover, GroundPlan, GroundPoint, RegionGroundKind, RegionWall}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** The deck of a bridge as triangles: its surface, its sides down to arches and piers, its lower side, and what keeps one from falling off.
 *
 * @param others of the cell: where one goes on as high, nothing stands between them
 * @param isNear with a railing of bars, that from afar is left out */
final class BridgeSheet(val ground: GroundPlan, val deck: BridgeDeck, others: ArraySeq[BridgeDeck], isNear: Boolean) {
  private val pieces = ground.pieces
  private val heights = ground.cell.heights
  val surface: CellGround = new CellGround(ground, hasKerbs = isNear, decks = ArraySeq.empty, deck)
  val solid: Sheet = surface.solid
  /** rails, sides down to the lower side, piers */
  val walls: mutable.ArrayBuffer[RegionWall] = mutable.ArrayBuffer.empty
  private val cover = if (deck.isStone) GroundCover.Ashlar else GroundCover.Concrete
  private val white = LinearColor.white

  private val soffits: Array[Double] = Array.tabulate(pieces.points.size)(i => deck.soffit(pieces.points(i).x, pieces.points(i).z))
  private val isOpen: Array[Boolean] = ground.uses.map(_ == RegionGroundKind.Open)

  addLowerSide()
  addSides()
  addPiers()

  private def isOpenAt(corner: Int): Boolean = isOpen(pieces.regions(corner / 3))

  private def addLowerSide(): Unit = {
    def lowerAt(point: Int): Pga3dPoint = pieces.points(point).at(soffits(point))
    val shown = ArraySeq.range(0, pieces.triangles).filter(triangle => !isOpenAt(3 * triangle)).map(triangle => Vector(0, 2, 1).map(i => pieces.corners(3 * triangle + i))).filterNot { corners =>
      corners.forall(point => soffits(point) < heights.bed(pieces.points(point).x, pieces.points(point).z) - 0.4)
    }
    // a vault stands as a wall at its foot, and its stones lie by its normal
    val normals = Array.fill(pieces.points.size)(Pga3dVector(0, 0, 0))
    for (corners <- shown) {
      val (a, b, c) = (lowerAt(corners(0)), lowerAt(corners(1)), lowerAt(corners(2)))
      val normal = Pga3dVector.crossRightHanded(b - a, c - a)
      val down = if (normal.y > 0) normal * -1.0 else normal
      for (point <- corners) normals(point) = normals(point) + down
    }
    val vertices = Array.fill(pieces.points.size)(-1)
    def vertexOf(point: Int): Int = {
      if (vertices(point) < 0) {
        val at = lowerAt(point)
        vertices(point) = solid.vertex(at.x, at.y, at.z, normals(point).normalizedByNorm, cover.ordinal, 0, LinearColor(0.8, 0.8, 0.8))
      }
      vertices(point)
    }
    for (corners <- shown) solid.triangle(vertexOf(corners(0)), vertexOf(corners(1)), vertexOf(corners(2)))
  }

  /** edges with nothing beyond them */
  private def addSides(): Unit = {
    val rim = new Rim(pieces, ArraySeq.range(0, pieces.corners.length).filter(corner => pieces.across(corner) >= 0 && !isOpenAt(corner) && isOpenAt(pieces.across(corner))))
    def isHigh(point: Int): Boolean = {
      val at = pieces.points(point)
      deck.height(at.x, at.z) > heights.bed(at.x, at.z) + 0.7
    }
    def isOpenTo(a: GroundPoint, b: GroundPoint): Boolean = {
      val beyond = (a + b) * 0.5 + (b - a).right * (0.3 / (b - a).length)
      others.exists(other => (other ne deck) && other.contains(beyond.x, beyond.z) && Math.abs(other.height(beyond.x, beyond.z) - deck.height(beyond.x, beyond.z)) < 0.8)
    }
    for (corner <- rim.corners) {
      val (from, to) = (pieces.corners(corner), pieces.corners(pieces.next(corner)))
      val (a, b) = (pieces.points(from), pieces.points(to))
      val (y, toY) = (surface.heightOf(from, corner), surface.heightOf(to, corner))
      val (top, toTop) = (deck.height(a.x, a.z), deck.height(b.x, b.z))
      val isGuarded = isHigh(from) && isHigh(to) && !isOpenTo(a, b)
      val (foot, toFoot) = (Math.min(soffits(from), y - 0.3), Math.min(soffits(to), toY - 0.3))
      def wall(rise: Double, thickness: Double): Unit = {
        val (c, d) = (rim.inner(from, corner, thickness), rim.inner(to, corner, thickness))
        solid.quad(a.at(foot), b.at(toFoot), b.at(toTop + rise), a.at(top + rise), cover.ordinal, 0, white)
        solid.quad(a.at(top + rise), b.at(toTop + rise), d.at(toTop + rise), c.at(top + rise), if (deck.isStone) GroundCover.Granite.ordinal else cover.ordinal, 0, white)
        solid.quad(d.at(toY), c.at(y), c.at(top + rise), d.at(toTop + rise), cover.ordinal, 0, white)
      }
      // for who comes from beside it, where it is too low to go under
      val side = Math.min(y - foot, toY - toFoot) - 0.5
      if (side > 0) walls += RegionWall(a.at(foot), b.at(toFoot), side)
      if (isGuarded) {
        val thickness = if (deck.isStone) 0.45 else 0.3
        walls += RegionWall(rim.inner(to, corner, thickness).at(toY), rim.inner(from, corner, thickness).at(y), 1.05)
      }
      if (!isGuarded) solid.quad(a.at(foot), b.at(toFoot), b.at(toY), a.at(y), cover.ordinal, 0, white)
      else if (deck.isStone) wall(rise = 1.05, thickness = 0.45)
      else {
        wall(rise = 0.18, thickness = 0.3)
        if (isNear) addRailing(rim.inner(from, corner, 0.15), rim.inner(to, corner, 0.15), top + 0.18, toTop + 0.18)
      }
    }
  }

  private def addRailing(a: GroundPoint, b: GroundPoint, y: Double, toY: Double): Unit = {
    val length = (b - a).length
    if (length < 0.05) return
    val aside = (b - a).right * (0.02 / length)
    val dark = LinearColor(0.35, 0.36, 0.38)
    def bar(from: GroundPoint, to: GroundPoint, low: Double, toLow: Double, height: Double): Unit = {
      solid.quad((from + aside).at(low), (to + aside).at(toLow), (to + aside).at(toLow + height), (from + aside).at(low + height), GroundCover.Concrete.ordinal, 0, dark)
      solid.quad((to - aside).at(toLow), (from - aside).at(low), (from - aside).at(low + height), (to - aside).at(toLow + height), GroundCover.Concrete.ordinal, 0, dark)
    }
    for (at <- Vector(0.12, 0.38, 0.64)) bar(a, b, y + at, toY + at, 0.03)
    bar(a, b, y + 0.88, toY + 0.88, 0.07)
    val posts = Math.max(1, Math.round(length / 1.6).toInt)
    for (i <- FastRange(posts)) {
      val share = i.toDouble / posts
      val at = a + (b - a) * share
      val along = (b - a) * (0.025 / length)
      val low = y + (toY - y) * share
      bar(at - along, at + along, low, low, 0.9)
    }
  }

  private def addPiers(): Unit =
    for ((at, way, width) <- deck.piers) {
      def reach(aside: GroundPoint): Double = Iterator.iterate(0.0)(_ + 0.5).takeWhile(out => out < 20 && deck.contains(at.x + aside.x * out, at.z + aside.z * out)).foldLeft(0.0)((_, out) => out)
      val (right, left) = (Math.max(0.4, reach(way.right) - 0.7), Math.max(0.4, reach(way.right * -1) - 0.7))
      val half = way * (width / 2)
      val corners = Vector(at + way.right * right - half, at + way.right * right + half, at - way.right * left + half, at - way.right * left - half)
      val foot = corners.map(corner => heights.bed(corner.x, corner.z)).min - 0.5
      if (deck.isArched || deck.soffit(at.x, at.z) > foot + 1.5) for (i <- 0 until 4) {
        val (a, b) = (corners(i), corners((i + 1) % 4))
        def top(at: GroundPoint): Double = deck.soffit(at.x, at.z) + 0.1
        walls += RegionWall(a.at(foot), b.at(foot), deck.height(at.x, at.z) - 0.5 - foot)
        // an arch comes down there by itself; what goes over the border is drawn once
        if (!deck.isArched && ground.cell.contains(at)) solid.quad(b.at(foot), a.at(foot), a.at(top(a)), b.at(top(b)), cover.ordinal, 0, white)
      }
    }
}

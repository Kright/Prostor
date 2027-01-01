package me.kright.prostor.loading

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.WorldCell

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** The squares of a [[CellWorld]] around the eye, each with the finer ones that are to take its place, and which of them are seen.
 *
 * A place is covered once: one of the coarsest is seen where it is there, and opens when all its finer ones cover their places, in one step. It closes before they go. */
private[loading] final class CellTree(world: CellWorld, val grids: ArraySeq[CellGrid]) {
  private val levels = grids.length
  /** of the coarsest, those that were begun */
  private val roots = mutable.LongMap[CellSquare]()
  /** of these, those that have finer ones or nearly want some */
  private val near = ArrayBuffer[CellSquare]()
  /** groups of the coarsest, by their keys */
  private val begunRoots = mutable.LongMap[ArraySeq[CellSquare]]()

  /** groups of the coarsest that are wanted and not begun, the nearest first */
  val waitingRoots: ArrayBuffer[(at: WorldCell, distance: Double)] = ArrayBuffer()
  /** finer ones that are wanted and not begun, the most urgent first */
  val waiting: ArrayBuffer[CellSquare] = ArrayBuffer()
  /** by levels: squares that are wanted */
  val wanted: Array[Int] = new Array(levels)
  /** finer ones that are wanted, and those of them that are there */
  var wantedFiner, thereFiner = 0

  private var areRootsKnown = false

  /** what is wanted from here on, on the way from one place to another */
  def plan(from: Pga3dPoint, to: Pga3dPoint, hasMoved: Boolean): Unit = {
    val way = new WayAhead(from, to)
    val length = (to - from).norm
    if (!areRootsKnown || (hasMoved && (waitingRoots.nonEmpty || !world.reachOf(0).isInfinite))) findRoots(from, length)
    java.util.Arrays.fill(wanted, 0)
    wanted(0) = waitingRoots.iterator.map(root => grids(0).within(root.at).length).sum + roots.size
    wantedFiner = 0
    thereFiner = 0
    waiting.clear()

    if (levels > 1) {
      val reached = world.reachOf(1) * CellTree.spare
      var kept = 0
      for (i <- near.indices) {
        val root = near(i)
        root.isNear = follow(root, way) < reached || root.finer.nonEmpty
        if (root.isNear) {
          near(kept) = root
          kept += 1
        }
      }
      near.dropRightInPlace(near.length - kept)
      addNear(from, way, reached, length)
    }
    waiting.sortInPlaceBy(_.urgency)
  }

  private def addNear(from: Pga3dPoint, way: WayAhead, reached: Double, length: Double): Unit = {
    val around = grids(0).range.near(from.x, from.z, reached + length)
    for (iz <- around.firstZ to around.lastZ; ix <- around.firstX to around.lastX) {
      val root = roots.getOrNull(CellGrid.keyOf(ix, iz))
      if (root != null && !root.isNear) {
        root.isNear = follow(root, way) < reached
        if (root.isNear) near += root
      }
    }
  }

  /** The coarsest are all wanted, or those within their reach. */
  private def findRoots(from: Pga3dPoint, length: Double): Unit = {
    areRootsKnown = true
    val (grid, reach) = (grids(0), world.reachOf(0))

    def distanceTo(group: WorldCell): Double = Math.hypot(Math.max(0, Math.max(group.west - from.x, from.x - group.east)), Math.max(0, Math.max(group.north - from.z, from.z - group.south))) - length

    if (reach.isInfinite && begunRoots.isEmpty && waitingRoots.isEmpty) waitingRoots ++= grid.groups.cells.map(at => (at = at, distance = distanceTo(at)))
    else if (reach.isInfinite) waitingRoots.mapInPlace(root => (at = root.at, distance = distanceTo(root.at)))
    else {
      waitingRoots.clear()
      val around = grid.groups.near(from.x, from.z, reach + length)
      for (iz <- around.firstZ to around.lastZ; ix <- around.firstX to around.lastX) {
        val at = WorldCell(ix, iz, around.side)
        if (!begunRoots.contains(CellGrid.keyOf(at)) && distanceTo(at) < reach) waitingRoots += ((at = at, distance = distanceTo(at)))
      }
      val gone = begunRoots.iterator.filter((_, squares) => distanceTo(grid.groupOf(squares(0).cell)) > reach * CellTree.spare).map(_._1).to(ArraySeq)
      gone.foreach(removeRoots)
    }
    waitingRoots.sortInPlaceBy(_.distance)
  }

  /** with all that is finer there */
  private def removeRoots(key: Long): Unit = {
    def remove(square: CellSquare): Unit = {
      square.finer.foreach(remove)
      square.finer = ArraySeq.empty
      if (square.group != null) world.detach(square)
    }

    for (root <- begunRoots.remove(key).get) {
      remove(root)
      roots -= CellGrid.keyOf(root.cell)
      near -= root
    }
  }

  /** the squares of a group of the coarsest, from now on */
  def beginRoots(cells: ArraySeq[WorldCell]): ArraySeq[CellSquare] = {
    val squares = cells.map(cell => new CellSquare(cell, level = 0, above = null, world))
    for (square <- squares) roots(CellGrid.keyOf(square.cell)) = square
    begunRoots(CellGrid.keyOf(grids(0).groupOf(cells(0)))) = squares
    squares
  }

  /** @return how far it is, infinite for one that nobody knows yet */
  private def follow(square: CellSquare, way: WayAhead): Double = {
    val (answer, finer) = (square.answer, square.level + 1)
    val box = square.box
    if (box != null) square.distance = way.roughlyTo(box, within = world.reachOf(Math.min(finer, levels - 1)) * CellTree.spare)
    // a square goes at so much more than the distance it comes at, or those at the border would come and go
    val reach = if (finer == levels) 0 else world.reachOf(finer) * (if (square.finer.exists(_.group != null)) CellTree.spare else 1)
    square.wantsFiner = answer != null && answer.isDivided && square.distance < reach
    if (square.wantsFiner) {
      if (square.finer.isEmpty) square.finer = finerOf(square, answer.nn)
      wanted(finer) += square.finer.length
      wantedFiner += square.finer.length
      square.finer.foreach { one =>
        follow(one, way)
        if (one.isThere) thereFiner += 1
        if (one.group == null) {
          one.urgency = one.distance + (finer - 1) * world.reachOf(levels - 1)
          waiting += one
        }
      }
    } else square.finer.foreach(unwant)
    square.distance
  }

  private def unwant(square: CellSquare): Unit = {
    square.wantsFiner = false
    square.finer.foreach(unwant)
  }

  private def finerOf(square: CellSquare, answer: CellAnswer): ArraySeq[CellSquare] = {
    val finer = square.level + 1
    val boxes = answer.finer
    if (grids(finer).side == square.cell.side || boxes == null) {
      val same = new CellSquare(square.cell, finer, square, world)
      same.box = answer.box
      same.answer = answer
      ArraySeq(same)
    } else for ((cell, box) <- grids(finer).within(square.cell).zip(boxes)) yield {
      val part = new CellSquare(cell, finer, square, world)
      part.box = box
      part
    }
  }

  /** Those that are to be seen from here on. */
  def show(share: LoopShare): Unit = near.foreach(show(_, share))

  private def show(square: CellSquare, share: LoopShare): Unit = if (square.finer.nonEmpty) {
    if (square.isOpen) {
      square.finer.foreach(show(_, share))
      // the finest first: so each step is a square and those that are the next finer ones, and never all below it
      if (!square.wantsFiner && square.isThere && !square.finer.exists(one => one.isOpen && one.isThere) && share.goesOn()) {
        square.finer.foreach(hide)
        square.isOpen = false
        world.draw(square, isSeen = true)
      }
    } else if (square.wantsFiner && square.finer.forall(_.covers) && share.goesOn()) {
      open(square)
      square.finer.foreach(show(_, share))
    }
  }

  private def open(square: CellSquare): Unit = {
    world.draw(square, isSeen = false)
    square.isOpen = true
    for (one <- square.finer) if (one.isThere) world.draw(one, isSeen = true) else open(one)
  }

  private def hide(square: CellSquare): Unit = {
    if (square.isOpen) square.finer.foreach(hide)
    square.isOpen = false
    world.draw(square, isSeen = false)
  }

  /** Those that are neither wanted nor seen go. */
  def leave(share: LoopShare): Unit = near.foreach(leave(_, share))

  private def leave(square: CellSquare, share: LoopShare): Unit = if (square.finer.nonEmpty) {
    square.finer.foreach(leave(_, share))
    if (!square.wantsFiner && !square.isOpen) {
      for (one <- square.finer) if (one.group != null && one.finer.isEmpty && share.goesOn()) world.detach(one)
      if (square.finer.forall(one => one.group == null && one.finer.isEmpty)) square.finer = ArraySeq.empty
    }
  }

  /** all that were begun, the coarser before the finer ones */
  def squares: ArraySeq[CellSquare] = {
    val all = ArraySeq.newBuilder[CellSquare]

    def add(square: CellSquare): Unit = {
      if (square.group != null) all += square
      square.finer.foreach(add)
    }

    roots.valuesIterator.foreach(add)
    all.result()
  }
}


private[loading] object CellTree {
  inline val spare = 1.25
}

package me.kright.prostor.region

import me.kright.gametools.mathutil.Bisection
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.WorldCell
import me.kright.prostor.region.surface.{CellFloors, CellReading, CellWalls, KnownCell, KnownCells, PushedPlace}

import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** The ground of a [[Region]] for who walks, drives or shoots in it, as it is drawn from near: streets with their kerbs, bridges, water, and walls. Any thread asks, as often as it likes; the words are those of a `Land` of `prostor-nature`.
 *
 * A cell is read when somebody asks for a place in it, some tenths of a second beside the loop. Until it is there the bare land answers, without bridges, kerbs and walls: [[isKnown]].
 *
 * @param executor  reads the cells; null: who asks first waits for them
 * @param solids    what else stands in a cell and lets nobody through; a pure function, asked on many threads
 * @param beyond    the height at x, z where no cell is; null: that of the region at its edge
 * @param mostCells that are held, 1 to 2 MB each; more if more are asked for all the time */
final class RegionGround(val region: Region, executor: Executor | Null, solids: RegionCell => ArraySeq[RegionSolid] = _ => ArraySeq.empty, beyond: ((Double, Double) => Double) | Null = null, mostCells: Int = 64) {
  import RegionGround.*

  private val cells: KnownCells = new KnownCells(region.cells, mostCells, executor)(square => KnownCell.of(region, square, solids)(housesOf))

  /** Under somebody at `y`: the highest of the ground and the bridges that is not over `y + 0.5`, metres over the sea. The half metre is for a wheel that has gone in, and for a step up. In water it is the bed. */
  def floor(x: Double, y: Double, z: Double): Double = {
    val cell = ask(x, z)
    val triangle = if (cell == null) -1 else cell.floors.under(x, z, y + step)
    if (cell == null || triangle < 0) bare(x, z) else cell.floors.height(triangle, x, z)
  }

  /** all there is to know of the [[floor]], written into `to`; twice its price */
  def floorAt(x: Double, y: Double, z: Double, to: RegionPoint): Unit = {
    val cell = ask(x, z)
    val triangle = if (cell == null) -1 else cell.floors.under(x, z, y + step)
    if (cell == null || triangle < 0) tellBare(x, z, to) else cell.floors.tell(triangle, x, z, to)
  }

  /** Out of houses, fences, rails and piers of bridges, posts and trunks, for who walks or drives: level, and no farther than needed. The same point if nothing is there.
   *
   * @param place  not under his feet: what ends lower or begins 1 m higher is not in his way
   * @param radius of the one who is pushed, metres, up to 10. By a step longer than that he comes through a wall */
  def push(place: Pga3dPoint, radius: Double = 0.3): Pga3dPoint = {
    val who = new PushedPlace(place.x, place.y, place.z, radius)
    var rounds = 0
    while (rounds < mostRounds && pushOnce(who)) rounds += 1
    if (rounds == 0) place else Pga3dPoint(who.x, place.y, who.z)
  }

  private def pushOnce(who: PushedPlace): Boolean = {
    val reach = who.radius + widestSolid
    val (lastX, lastZ) = (cellOf(who.x + reach), cellOf(who.z + reach))
    var isMoved = false
    var ix = cellOf(who.x - reach)
    while (ix <= lastX) {
      var iz = cellOf(who.z - reach)
      while (iz <= lastZ) {
        val cell = known(cells.ask(ix, iz))
        if (cell != null && cell.walls.push(who)) isMoved = true
        iz += 1
      }
      ix += 1
    }
    isMoved
  }

  /** Metres from a point along a unit vector to the ground, a bridge, a wall or a post, from either side; 0 from under the ground, infinity if nothing is met `within` so many. Roofs are not known to it. Cells that nobody has asked for are bare land, and stay it. */
  def hit(from: Pga3dPoint, way: Pga3dVector, within: Double): Double = {
    var far = 0.0
    var over = Double.NaN
    while (far < within) {
      // a hair farther, to be within the next square
      val (x, z) = (from.x + way.x * (far + 1e-7), from.z + way.z * (far + 1e-7))
      val (column, row) = (Math.floor(x / square), Math.floor(z / square))
      val next = Math.min(within, Math.max(far + 1e-6, Math.min(leaves(from.x, way.x, column), leaves(from.z, way.z, row))))
      val cell = known(cells.get(cellOf(x), cellOf(z)))
      if (cell == null) {
        val before = if (over.isNaN) from.y + way.y * far - bare(from.x + way.x * far, from.z + way.z * far) else over
        over = from.y + way.y * next - bare(from.x + way.x * next, from.z + way.z * next)
        if (before > 0 && over <= 0) return far + (next - far) * before / (before - over)
      } else {
        over = Double.NaN
        val number = cell.floors.squares.squareAt(x, z)
        val found = Math.min(cell.floors.hit(number, from.x, from.y, from.z, way.x, way.y, way.z, within), cell.walls.hit(number, from.x, from.y, from.z, way.x, way.y, way.z, within))
        // one that lies in the next squares too may be met there behind another
        if (found <= next + 1e-6) return found
        // in the ground: it has come through an upright side, of a kerb or a quay, which is no triangle here
        if (isInside(cell, from, way, next - 1e-6)) return Bisection.search(far, next, maxIterations = 14)(!isInside(cell, from, way, _))
      }
      far = next
    }
    Double.PositiveInfinity
  }

  private def isInside(cell: KnownCell, from: Pga3dPoint, way: Pga3dVector, far: Double): Boolean =
    cell.floors.isUnder(from.x + way.x * far, from.y + way.y * far, from.z + way.z * far)

  /** All faces that are not farther than that, for the shapes of a physics engine. */
  def walls(x: Double, z: Double, radius: Double): ArraySeq[RegionWall] = {
    val found = mutable.LinkedHashSet.empty[RegionWall]
    for (reading <- readings(x, z, radius); case cell: KnownCell <- Option(reading.cell)) cell.walls.near(x, z, radius, found)
    ArraySeq.from(found)
  }

  /** The house at a place on its wall, on its roof or in it; null for none. Of parts that lie over one another the smallest. */
  def buildingAt(place: Pga3dPoint): Building | Null = {
    val cell = ask(place.x, place.z)
    if (cell == null) null else cell.houseAt(place, region.heights)
  }

  /** Whether all that lies so near is there, or has been found impossible to make. It begins to read what is not: ask for as far as one comes in a second or two. */
  def isKnown(x: Double, z: Double, radius: Double): Boolean = {
    val (lastX, lastZ) = (cellOf(x + radius), cellOf(z + radius))
    var isAll = true
    var ix = cellOf(x - radius)
    while (ix <= lastX) {
      var iz = cellOf(z - radius)
      while (iz <= lastZ) {
        val reading = cells.ask(ix, iz)
        if (reading != null && !reading.isDone) isAll = false
        iz += 1
      }
      ix += 1
    }
    isAll
  }

  /** Waits until it [[isKnown]], and works itself meanwhile: at the start of a game, or after a jump.
   *
   * @throws java.util.concurrent.ExecutionException for a cell that cannot be made: there the bare land goes on to answer */
  def await(x: Double, z: Double, radius: Double): Unit = readings(x, z, radius).foreach(_.await())

  /** asks for all of them at once */
  private def readings(x: Double, z: Double, radius: Double): IndexedSeq[CellReading] =
    for (ix <- cellOf(x - radius) to cellOf(x + radius); iz <- cellOf(z - radius) to cellOf(z + radius); case reading: CellReading <- Option(cells.ask(ix, iz))) yield reading

  /** of a cell that is known already, or the whole of it is read for them */
  private def housesOf(square: WorldCell): ArraySeq[Building] = {
    val cell = known(cells.get(square.ix, square.iz))
    if (cell == null) region.cell(square).buildings else cell.own
  }

  /** null before it is read, and beyond the region */
  private def ask(x: Double, z: Double): KnownCell | Null = known(cells.ask(cellOf(x), cellOf(z)))

  private def bare(x: Double, z: Double): Double = {
    val outside = beyond
    if (outside == null || region.cells.contains(x, z)) region.heights.bed(x, z) else outside(x, z)
  }

  private def tellBare(x: Double, z: Double, to: RegionPoint): Unit = {
    val height = bare(x, z)
    val (leanX, leanZ) = (bare(x - 0.25, z) - bare(x + 0.25, z), bare(x, z - 0.25) - bare(x, z + 0.25))
    val share = 1 / Math.sqrt(leanX * leanX + leanZ * leanZ + 0.25)
    to.height = height
    to.normalX = leanX * share
    to.normalY = 0.5 * share
    to.normalZ = leanZ * share
    to.kind = null
    to.water = if (beyond == null || region.cells.contains(x, z)) Math.max(region.heights.water(x, z) - height, 0) else 0
    to.isBridge = false
  }
}


private object RegionGround {
  /** metres that one goes up without a wall */
  private inline val step = 0.5
  /** metres that something round of the cell beside may reach over the border */
  private inline val widestSolid = 5.0
  private inline val mostRounds = 4
  private val square = CellFloors.side

  private def cellOf(metres: Double): Int = Math.floor(metres / RegionCell.side).toInt

  /** null before it is there */
  private def known(reading: CellReading | Null): KnownCell | Null = if (reading == null) null else reading.cell

  /** metres along a way to where it leaves a square */
  private def leaves(from: Double, way: Double, number: Double): Double =
    if (way > 0) ((number + 1) * square - from) / way else if (way < 0) (number * square - from) / way else Double.PositiveInfinity
}

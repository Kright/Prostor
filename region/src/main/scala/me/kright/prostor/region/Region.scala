package me.kright.prostor.region

import me.kright.prostor.model.{CellRange, Placement, WorldCell}

import scala.collection.immutable.ArraySeq


/** A piece of land with all that stands on it, of any size, laid out cell by cell. Never changes, so any thread asks. */
trait Region {
  /** For whoever keeps what is made of it: other data have another key, and so have the same data that are understood in another way. */
  def key: String

  /** each with [[RegionCell.side]] */
  def cells: CellRange

  /** It may be made at each call and take a tenth of a second: hold it, and ask beside the loop. Beyond [[cells]] it is empty. */
  def cell(at: WorldCell): RegionCell

  /** Whether any cell of it lies in a square of any side: where none does, what is seen from afar is all there is. */
  def hasCells(within: WorldCell): Boolean = cells.overlaps(within)

  /** Whether a square of any side is nothing but the open sea, from border to border. Such a square is neither asked for nor drawn: one sheet of water is there for all of them. */
  def isOpenSea(within: WorldCell): Boolean = false

  /** What lies in a square of [[GroundMap.side]], for who sees it from afar. To make it out of cells takes a second: who has them on a disk keeps it there too.
   *
   * @param along points along the side, [[GroundMap.most]] or so many times fewer as is a power of two */
  def groundMap(square: WorldCell, along: Int): GroundMap = {
    val whole = GroundMap.of(this, square)(cell)
    if (along == GroundMap.most) whole else whole.coarser(GroundMap.most / along)
  }

  /** What lies around the region, for each square of any side that touches it: large areas, main roads, rivers, how towns are built. It is told at once and the same each time, for squares that have both it and cells are kept on the disk; a region that has another land around has another [[key]].
   *
   * @return null where nothing is known */
  def overview(of: WorldCell): RegionOverview | Null = null

  /** of the whole region */
  def heights: RegionHeights

  /** where on the Earth its 0, 0 is; null for a region that is nowhere */
  def middle: GeoPoint | Null

  /** what is to stand in a picture of it; empty where nobody asks for it */
  def attribution: String

  /** the frame of a house on its place in the region: what is counted from its foot, as a [[HouseBody]] of it, stands there */
  final def stand(house: Building): Placement = Placement.at(house.foot.x, heights.land(house.foot.x, house.foot.z), house.foot.z)

  /** Anything else that a cell can answer alone: other colours, more trees, no rails.
   *
   * @param key    another one when `change` is another
   * @param change called by any thread, for the same cell again too; it leaves the heights and the square as they are */
  final def changed(key: String)(change: RegionCell => RegionCell): Region = new ChangedRegion(this, s"${this.key} $key", change)

  /** With a program's own houses, all of them in its cells. A house of the region goes, and trees with it, where its foot lies in `within` or a new one stands in its place.
   *
   * @param key    of these houses, in words; what is made of them is known by their numbers too
   * @param within a district whose houses all go; null for none but those in the way */
  final def withBuildings(key: String, buildings: ArraySeq[Building], within: GroundShape | Null = null): Region = {
    val own = new OwnBuildings(cells, buildings, within)
    changed(s"$key ${own.hash}")(own.change)
  }
}


object Region {
  /** A place that a program has invented, or knows from its own data; it is all made here, in a second for some thousand houses. Metres from any middle one likes, x to the east and z to the south.
   * Streets that share a point meet there with a junction, and so do those that cross on one layer. A pavement of a street goes where a [[StreetKind.Sidewalk]] lies beside it.
   * Mistakes in the lists are told in words.
   *
   * @param name    in the [[Region.key]], with a hash of all that is here: other lists have another key by themselves
   * @param ground  metres over the sea, without beds of waters
   * @param heights in place of `ground`, with beds for `waters` in them; null for those of `ground`
   * @param middle  where on the Earth 0, 0 is, by which the sun, the paint and the usual side of a street go; null for nowhere */
  def of(name: String, streets: ArraySeq[Street] = ArraySeq.empty, buildings: ArraySeq[Building] = ArraySeq.empty, areas: ArraySeq[RegionArea] = ArraySeq.empty, waters: ArraySeq[RegionWater] = ArraySeq.empty,
         rows: ArraySeq[RegionRow] = ArraySeq.empty, rails: ArraySeq[Rail] = ArraySeq.empty, spots: ArraySeq[RegionSpot] = ArraySeq.empty,
         ground: GroundPoint => Double = _ => 0, heights: RegionHeights | Null = null, middle: GeoPoint | Null = null): Region =
    new RegionMaker(name, streets, buildings, areas, waters, rows, rails, spots, ground, heights, middle).region
}

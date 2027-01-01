package me.kright.prostor.region

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.{CellRange, HeightMap}

import scala.collection.immutable.ArraySeq

/** The ground of a region without its houses, and the water in it, metres over the sea. Any thread asks for any place: beyond the region heights go on level from its edge. */
trait RegionHeights {
  /** The ground with the beds in it, 1 to 4 m deep, of seas, rivers and lakes: what is seen under the water. Where it is less than [[water]] there is water. */
  def bed(x: Double, z: Double): Double

  /** of [[bed]], as it is lit; its `y` is 1 where the ground is level */
  def bedNormal(x: Double, z: Double): Pga3dVector

  /** The ground as it would be without the beds: beside a river it stays 1 m over the water up to its very edge, where [[bed]] goes down already. What stands on a quay stands here. */
  def land(x: Double, z: Double): Double

  /** The level of the water nearest to a place; far from any it is the ground, and over dry ground it never stands. */
  def water(x: Double, z: Double): Double

  /** What one sees from above: the water where there is some, else the ground. */
  def seen(x: Double, z: Double): Double = {
    val level = water(x, z)
    if (bed(x, z) < level - RegionHeights.leastDeep) level else land(x, z)
  }

  /** For who draws one level for all, as a `Land` of `prostor-nature`: that of the sea, else the lowest of the region, by which no dry land is flooded; minus infinity if there is no water. */
  def waterLevel: Double

  /** The same ground for who looks from far away: with points up to `step` metres from each other where there are such, so that not all of a large region is read. */
  def coarser(step: Double): RegionHeights = this
}


object RegionHeights {
  /** Of the reckoning of [[of]]: it goes up when the same data give other heights. A part of the names of files with them. */
  val version = 3

  /** metres of water over a bed, a little less than the 1 m that beds have at least: rounding makes no puddles */
  private[region] inline val leastDeep = 0.9

  /** metres that they go on beyond the cells they are made for */
  val margin: Double = 500

  /** a plain without a slope
   *
   * @param waterLevel of the water where some is cut into the plain; without it there is none */
  def level(height: Double, waterLevel: Double = Double.NegativeInfinity): RegionHeights = {
    def flat(height: Double): HeightMap = HeightMap.around(half = 1, cell = 1)((_, _) => height)
    val ground = flat(height)
    new GridHeights(ground, if (waterLevel == Double.NegativeInfinity) ground else flat(waterLevel), waterLevel)
  }

  /** with a step of 10 m, or of 20 for what is wider than 7 km */
  def of(cells: CellRange, terrain: GroundPoint => Double, waters: IterableOnce[RegionWater]): GridHeights = of(cells, terrain, waters, usualStep(cells))

  /** metres from a height to the next */
  def usualStep(cells: CellRange): Double = if (Math.max(cells.columns, cells.rows) * cells.side <= 7000) 10 else 20

  /** All in one grid, as [[HeightsMaker]] makes it. */
  def of(cells: CellRange, terrain: GroundPoint => Double, waters: IterableOnce[RegionWater], step: Double): GridHeights = {
    val all = ArraySeq.from(waters)
    new HeightsMaker(cells, terrain, _ => all, step).all
  }

  /** A program's own ground, to a grid of 5 m up to 3 km and of [[usualStep]] beyond: it stays as it is but for the waters, which are let into it: a sea at 0, a lake 1 m under the lowest ground in it, a river 1 m under the ground along it. */
  def bare(cells: CellRange, ground: GroundPoint => Double, waters: IterableOnce[RegionWater]): GridHeights = {
    val all = ArraySeq.from(waters)
    val step = if (Math.max(cells.columns, cells.rows) * cells.side <= 3000) 5 else usualStep(cells)
    new HeightsMaker(cells, ground, _ => all, step, isBare = true).all
  }
}

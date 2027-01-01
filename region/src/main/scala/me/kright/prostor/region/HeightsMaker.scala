package me.kright.prostor.region

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.{CellRange, HeightMap}

/** Makes the ground of a region out of heights that were measured from above, roofs and trees among them, as those of satellites: what is narrower than a block of houses and stands out is cut off, and what is left is smoothed over 30 m.
 * It is made square by square, each with as much around it as has a say in it; only the levels of whole rivers and lakes are found at the beginning, for all of them.
 *
 * @param cells   the ground is made for, with [[RegionHeights.margin]] around
 * @param terrain metres over the sea; called by several threads
 * @param waters  all that touch some cells, whole or cut along the cells; streams and basins make no bed; called by several threads
 * @param step    from a height to the next, metres
 * @param isBare  `terrain` is the ground itself: nothing is cut off and nothing smoothed, and waters are let into it by a metre */
final class HeightsMaker(cells: CellRange, terrain: GroundPoint => Double, waters: CellRange => IterableOnce[RegionWater], val step: Double, isBare: Boolean = false) {
  import HeightsMaker.*

  private val (x, z) = (cells.west - RegionHeights.margin, cells.north - RegionHeights.margin)
  /** rows from the north and columns from the west */
  val whole: GridPart = GridPart(0, 0, rows = Math.ceil((cells.south + RegionHeights.margin - z) / step).toInt + 1, columns = Math.ceil((cells.east + RegionHeights.margin - x) / step).toInt + 1)

  private def steps(metres: Double): Int = Math.round(metres / step).toInt

  /** by a shore the data have the floor of the sea under dry land, by a cliff 200 m of it */
  private val shore = if (isBare) 0 else steps(300)
  private val roof = if (isBare) 0 else steps(45)
  private val blur = if (isBare) 0 else steps(30)
  /** at the edge of a river the data may have a few points 400 m deep */
  private val pit = if (isBare) 0 else steps(150)

  private val blocks = new GridBlocks(whole)
  private val water = new WaterMask(blocks)
  markWaters()
  private val isBySea = water.has(whole, WaterMask.sea)
  private val surface = surfaceOfWaters
  private val levels = new WaterLevels(water, surface, step, isBare)
  /** as [[RegionHeights.waterLevel]] */
  val waterLevel: Double = if (isBySea) 0 else levels.lowest

  /** Sea and nothing else: its bed is at [[HeightsMaker.bedOfSea]], and its level at 0. */
  def isOpenSea(part: GridPart): Boolean = water.isOpenSea(part.wider(bank, whole))

  /** Any thread; parts beside each other agree where they have the same points. */
  def part(part: GridPart): GridHeights = {
    val (ground, seen) = made(part)
    new GridHeights(toMap(part, ground(_, _)), toMap(part, seen(_, _)), waterLevel)
  }

  /** all of it in one grid */
  def all: GridHeights = {
    val (ground, seen) = (ArrayView2dFlat[Double](whole.rows, whole.columns), ArrayView2dFlat[Double](whole.rows, whole.columns))
    blocks.sideBySide(Iterator.range(0, blocks.count)) { number =>
      val block = blocks(number)
      val (ofBlock, seenOfBlock) = made(block)
      block.foreach { (row, column) =>
        ground(row, column) = ofBlock(row, column)
        seen(row, column) = seenOfBlock(row, column)
      }
    }
    new GridHeights(new HeightMap(x, z, step, ground), new HeightMap(x, z, step, seen), waterLevel)
  }

  private def toMap(part: GridPart, height: (Int, Int) => Double): HeightMap = {
    val heights = ArrayView2dFlat[Double](part.rows, part.columns)
    for (row <- FastRange(part.rows); column <- FastRange(part.columns)) heights(row, column) = height(part.firstRow + row, part.firstColumn + column)
    new HeightMap(x + part.firstColumn * step, z + part.firstRow * step, step, heights)
  }

  /** @return beds, and levels of water that are seen */
  private def made(part: GridPart): (HeightGrid, HeightGrid) = {
    val around = part.wider(Math.max(shore + 2 * roof + 2 * blur, levels.reach), whole)
    if (water.isOpenSea(around)) return (new HeightGrid(part).fill((_, _) => bedOfSea), new HeightGrid(part))

    val dry = withoutRoofs(around).mean(blur).mean(blur)
    if (!water.has(around, WaterMask.wet)) return (dry, dry)

    val (level, excess, share) = (levels.level(around, otherwise = dry), if (isBare) null else levels.excess(part), water.grid(part.wider(bank, whole), WaterMask.wet).mean(bank))
    val ground = new HeightGrid(part).fill { (row, column) =>
      val (height, over) = (dry(row, column), if (excess == null) 0 else excess(row, column))
      val smooth = if (over == 0) height else Math.max(height - over, Math.min(height, level(row, column) + 1))
      if (water.isWet(row, column)) level(row, column) - 1 - 3 * Math.clamp(share(row, column) * 2 - 1, 0.0, 1.0)
      else if (share(row, column) > 0) Math.max(smooth, level(row, column) + 1) else smooth
    }
    // a pond on a hill is no water over the valley beside it
    (ground, new HeightGrid(part).fill((row, column) => if (share(row, column) > 0) level(row, column) else Math.min(level(row, column), ground(row, column))))
  }

  /** right but for what is nearer to the edge of the part than all that has a say in it */
  private def withoutRoofs(part: GridPart): HeightGrid = {
    val bySea = if (isBySea && !isBare) water.grid(part, WaterMask.sea).most(shore) else null
    new HeightGrid(part).fill { (row, column) =>
      val height = measured(row, column)
      if (water.isSea(row, column)) 0 else if (bySea != null && !water.isWet(row, column) && (height < -8 || height < 1 && bySea(row, column) == 1)) 1 else height
    }.least(roof).most(roof)
  }

  /** on rivers, lakes and canals */
  private def surfaceOfWaters: SparseGrid = {
    val surface = new SparseGrid(blocks)
    blocks.sideBySide(Iterator.range(0, blocks.count).filter(number => water.has(blocks(number), WaterMask.wet, isNotOf = WaterMask.sea))) { number =>
      val block = blocks(number)
      val around = block.wider(2 * pit + 2 * roof + shore, whole)
      val open = withoutRoofs(around)
      val highest = new HeightGrid(around).fill((row, column) => if (water.isWet(row, column)) open(row, column) else Double.NegativeInfinity).most(pit)
      val lid = new HeightGrid(around).fill((row, column) => if (water.isWet(row, column)) highest(row, column) else Double.PositiveInfinity).least(pit)
      block.foreach((row, column) => if (water.isInland(row, column)) surface(row, column) = if (isBare) open(row, column) - 1 else if (lid(row, column) - open(row, column) > 15) lid(row, column) else open(row, column))
    }
    surface
  }

  private def markWaters(): Unit = {
    blocks.sideBySide(Iterator.range(0, blocks.count)) { number =>
      val block = blocks(number)
      // what ends at a border is known to either side of it
      val near = CellRange.around(x + (block.firstColumn - 1) * step, z + (block.firstRow - 1) * step, x + block.endColumn * step, z + block.endRow * step, cells.side)
      for (one <- waters(near).iterator if WaterMask.of(one.kind) != 0) mark(one, block)
    }
    // they end where the cells do: they go on by as much as makes a bed whole at the border, a sea as far as the data have one
    def nearest(at: Int, from: Double, to: Double): Int = Math.clamp(at, Math.ceil(from / step).toInt, Math.ceil(to / step).toInt - 1)

    blocks.sideBySide(Iterator.range(0, blocks.count)) { number =>
      val block = blocks(number)
      block.foreach { (row, column) =>
        val (inRow, inColumn) = (nearest(row, cells.north - z, cells.south - z), nearest(column, cells.west - x, cells.east - x))
        val away = Math.max(Math.abs(row - inRow), Math.abs(column - inColumn))
        if (away > 0 && (away <= bank + 1 || water.isSea(inRow, inColumn) && measured(row, column) < 1)) water.set(row, column, water(inRow, inColumn))
      }
    }
  }

  private def mark(one: RegionWater, block: GridPart): Unit = {
    val (box, kind) = (Jts.box(one.shape.outline), WaterMask.of(one.kind))
    for (row <- Math.max(block.firstRow, Math.ceil((box.getMinY - z) / step).toInt) to Math.min(block.endRow - 1, Math.floor((box.getMaxY - z) / step).toInt);
         column <- Math.max(block.firstColumn, Math.ceil((box.getMinX - x) / step).toInt) to Math.min(block.endColumn - 1, Math.floor((box.getMaxX - x) / step).toInt))
      if (one.shape.contains(x + column * step, z + row * step)) water.add(row, column, kind)
  }

  private def measured(row: Int, column: Int): Double = terrain(GroundPoint(x + column * step, z + row * step))
}


object HeightsMaker {
  /** metres, away from the shore */
  val bedOfSea: Double = -4

  /** steps from the edge of a water to where its bed is deepest */
  private val bank = 3
}

package me.kright.prostor.light.shadow

/** Which tiles of the pages of a [[ShadowAtlas]] are taken; no device. A page is a tree of quarters, each knows the largest free tile in
 * it: a tile is found and given back by a walk of six steps, and four free quarters are one again by themselves.
 *
 * A tile goes into the tightest place there is, so what is whole stays whole. In an empty pool, tiles taken from the largest to the least
 * fit as long as their area does; one that has lived long has holes. A tile of [[ShadowTile.largeSide]] takes the room of any four empty pages. */
private[light] final class ShadowTilePool(val label: String, val pageLimit: Int) {
  require(pageLimit > 0 && pageLimit <= ShadowTilePool.maxPages, s"$label: $pageLimit pages, they are 1 to ${ShadowTilePool.maxPages}")

  /** Page after page, level after level from the whole page down, by the curve. 1 + the level of the largest free tile, 0 for none, and
   * [[ShadowTilePool.Taken]] for a tile, below which all is as if free. */
  private val nodes = new Array[Byte](pageLimit * ShadowTilePool.pageNodes)
  for (page <- 0 until pageLimit; level <- 0 to ShadowTile.pageLevel) {
    val first = nodeOf(page, level, code = 0)
    java.util.Arrays.fill(nodes, first, first + ShadowTilePool.nodesOf(level), (level + 1).toByte)
  }

  /** by a page that a large tile has: the next one of that tile, -1 after the last */
  private val nextOfLarge = new Array[Int](pageLimit)

  private var taken = 0L
  private var open = pageLimit

  /** those that are not [[shut]] */
  def openPages: Int = open

  /** an empty page has no tiles until [[reopen]] */
  def shut(page: Int): Unit = if (!isShut(page)) {
    if (!isEmpty(page)) throw new IllegalStateException(s"$label: the page $page is to be shut and has tiles")
    setWhole(page, ShadowTilePool.Shut)
    open -= 1
  }

  def reopen(): Unit = {
    var page = 0
    while (page < pageLimit) {
      if (isShut(page)) setWhole(page, ShadowTile.pageLevel + 1)
      page += 1
    }
    open = pageLimit
  }

  def isShut(page: Int): Boolean = whole(page) == ShadowTilePool.Shut

  /** of all pages that are open */
  def texels: Long = open.toLong * ShadowTile.pageSide * ShadowTile.pageSide

  /** of all tiles */
  def takenTexels: Long = taken

  def hasRoom(side: Int): Boolean = if (side == ShadowTile.largeSide) hasRoomForLarge else pageFor(side) >= 0

  def isEmpty(page: Int): Boolean = whole(page) == ShadowTile.pageLevel + 1

  /** where [[take]] puts a tile that is not a large one, -1 if there is no room */
  def pageFor(side: Int): Int = tightestPage(ShadowTile.levelOf(side))

  private[light] def refuse(side: Int): Nothing = {
    throw new IllegalStateException(s"$label: no room for a tile of side $side, $taken texels of $texels in $open pages are taken: ask `hasRoom` first")
  }

  def take(side: Int): ShadowTile = if (side == ShadowTile.largeSide) takeLarge() else {
    val level = ShadowTile.levelOf(side)
    val page = pageFor(side)
    if (page < 0) refuse(side)

    var code = 0
    var at = ShadowTile.pageLevel
    while (at > level) {
      at -= 1
      code = tightestQuarter(page, at, code, level)
    }
    set(page, level, code, ShadowTilePool.Taken)
    taken += side.toLong * side
    ShadowTile(page, level, code)
  }

  def give(tile: ShadowTile): Unit = if (tile.side == ShadowTile.largeSide) giveLarge(tile) else {
    if (tile.page >= pageLimit || nodes(nodeOf(tile.page, tile.level, tile.code)) != ShadowTilePool.Taken) {
      refuseGiven(tile)
    }
    set(tile.page, tile.level, tile.code, tile.level + 1)
    taken -= tile.side.toLong * tile.side
  }

  private def refuseGiven(tile: ShadowTile): Nothing = {
    throw new IllegalArgumentException(s"$label: the tile ${tile.text} is given back and is not taken")
  }

  private def hasRoomForLarge: Boolean = {
    var empty = 0
    var page = 0
    while (page < pageLimit && empty < ShadowTilePool.pagesOfLarge) {
      if (isEmpty(page)) empty += 1
      page += 1
    }
    empty == ShadowTilePool.pagesOfLarge
  }

  /** its page is the first of the four */
  private def takeLarge(): ShadowTile = {
    if (!hasRoomForLarge) refuse(ShadowTile.largeSide)

    var first = -1
    var page = pageLimit - 1
    var left = ShadowTilePool.pagesOfLarge
    while (left > 0) {
      if (isEmpty(page)) {
        left -= 1
        setWhole(page, if (left == 0) ShadowTilePool.Large else ShadowTilePool.OfLarge)
        nextOfLarge(page) = first
        first = page
      }
      page -= 1
    }
    taken += ShadowTile.largeSide.toLong * ShadowTile.largeSide
    ShadowTile(first, ShadowTile.largeLevel, code = 0)
  }

  private def giveLarge(tile: ShadowTile): Unit = {
    if (tile.page >= pageLimit || whole(tile.page) != ShadowTilePool.Large) refuseGiven(tile)
    var page = tile.page
    while (page >= 0) {
      setWhole(page, ShadowTile.pageLevel + 1)
      page = nextOfLarge(page)
    }
    taken -= tile.side.toLong * tile.side
  }

  private def whole(page: Int): Int = nodes(nodeOf(page, ShadowTile.pageLevel, code = 0))

  private def setWhole(page: Int, value: Int): Unit = nodes(nodeOf(page, ShadowTile.pageLevel, code = 0)) = value.toByte

  /** -1 if there is none */
  private def tightestPage(level: Int): Int = {
    var best = -1
    var bestFree = Int.MaxValue
    var page = 0
    while (page < pageLimit) {
      val free = whole(page)
      if (free > level && free < bestFree) {
        best = page
        bestFree = free
      }
      page += 1
    }
    best
  }

  /** of the four of level `at` from `code` on, one with room for a tile of `level`: the code where it begins */
  private def tightestQuarter(page: Int, at: Int, code: Int, level: Int): Int = {
    var best = -1
    var bestFree = Int.MaxValue
    var quarter = 0
    while (quarter < 4) {
      val quarterCode = code + (quarter << 2 * at)
      val free = nodes(nodeOf(page, at, quarterCode)).toInt
      if (free > level && free < bestFree) {
        best = quarterCode
        bestFree = free
      }
      quarter += 1
    }
    best
  }

  private def set(page: Int, level: Int, code: Int, value: Int): Unit = {
    nodes(nodeOf(page, level, code)) = value.toByte
    var above = level + 1
    while (above <= ShadowTile.pageLevel) {
      nodes(nodeOf(page, above, code)) = largestIn(page, above, code).toByte
      above += 1
    }
  }

  private def largestIn(page: Int, level: Int, code: Int): Int = {
    val first = nodeOf(page, level - 1, code >> 2 * level << 2 * level)
    var largest = 0
    var free = 0
    var quarter = 0
    while (quarter < 4) {
      val value = nodes(first + quarter).toInt
      largest = Math.max(largest, value)
      if (value == level) free += 1
      quarter += 1
    }
    if (free == 4) level + 1 else largest
  }

  private def nodeOf(page: Int, level: Int, code: Int): Int =
    page * ShadowTilePool.pageNodes + ShadowTilePool.nodesAbove(level) + (code >> 2 * level)
}


private[light] object ShadowTilePool {
  /** of the number a tile is kept in */
  inline val maxPages = 1 << 18

  private inline val Taken = -1
  private inline val Shut = -2
  /** the first page of a large tile, and the others */
  private inline val Large = -3
  private inline val OfLarge = -4
  private inline val pagesOfLarge = 1 << 2 * (ShadowTile.largeLevel - ShadowTile.pageLevel)
  private inline val pageNodes = ((1 << 2 * (ShadowTile.pageLevel + 1)) - 1) / 3

  private inline def nodesOf(level: Int): Int = 1 << 2 * (ShadowTile.pageLevel - level)

  private inline def nodesAbove(level: Int): Int = (nodesOf(level) - 1) / 3
}

package me.kright.prostor.light.shadow

/** A square place in a [[ShadowAtlas]], as a number, so that keeping one makes no object. */
private[light] opaque type ShadowTile = Int


/** Sides are powers of two from [[leastSide]] to [[pageSide]], levels from 0 to [[pageLevel]]. A place is counted in cells of the least side by
 * the curve of Morton: a tile is a run of them that begins at a multiple of its length. One of [[largeSide]] is an image of its own. */
object ShadowTile {
  inline val leastSide = 64
  private[light] inline val pageLevel = 5
  inline val pageSide = leastSide << pageLevel
  private[light] inline val largeLevel = pageLevel + 1
  inline val largeSide = leastSide << largeLevel

  /** of the number of a cell in its page */
  private inline val codeBits = 2 * pageLevel
  private[light] inline val levelBits = 3
  private inline val evenBits = 0x55555555

  given CanEqual[ShadowTile, ShadowTile] = CanEqual.derived

  private[light] def levelOf(side: Int): Int = {
    if (side < leastSide || side > largeSide || Integer.bitCount(side) != 1) {
      throw new IllegalArgumentException(s"a tile of shadows of side $side: it is a power of two from $leastSide to $largeSide")
    }
    Integer.numberOfTrailingZeros(side / leastSide)
  }

  def array(length: Int): Array[ShadowTile] = new Array[Int](length)

  /** @param code of its first cell */
  private[light] def apply(page: Int, level: Int, code: Int): ShadowTile = (page << levelBits | level) << codeBits | code

  extension (tile: ShadowTile) {
    def page: Int = tile >>> (levelBits + codeBits)

    /** texels from the left of the page */
    def x: Int = Integer.compress(code, evenBits) * leastSide

    /** texels from the top of the page */
    def y: Int = Integer.compress(code, ~evenBits) * leastSide

    def side: Int = leastSide << level

    private[light] def level: Int = tile >>> codeBits & (1 << levelBits) - 1

    private[light] def code: Int = tile & (1 << codeBits) - 1

    def text: String = s"${tile.side}x${tile.side} at (${tile.x}, ${tile.y}) of page ${tile.page}"
  }
}

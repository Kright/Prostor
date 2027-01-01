package me.kright.prostor.region

/** Trees in a row, a hedge, a wall.
 *
 * @param line       cut at the border of the cell
 * @param material   null for what is usual there
 * @param isRim      around a basin, on the edge of its water
 * @param isOnBridge a parapet: the deck has its own, and this one is not drawn
 * @param isHeightGuessed `height` is a guess: trees then are as high as their kind grows
 * @param species    and `leaves` of trees, as of a [[RegionSpot]]
 * @param tags       whatever else its source tells, for a program: nothing here reads them */
final case class RegionRow(id: Long, line: GroundLine, kind: RowKind, height: Double, material: RowMaterial | Null = null, isRim: Boolean = false, isOnBridge: Boolean = false, isHeightGuessed: Boolean = false,
                     species: String = "", leaves: LeafKind | Null = null, tags: Map[String, String] = Map.empty)


object RegionRow {
  /** @param height   metres, NaN for the usual one
   *  @param material null for the usual one
   *  @param id       less than 0 for one that is made of its points */
  def of(line: GroundLine, kind: RowKind, height: Double = Double.NaN, material: RowMaterial | Null = null, id: Long = -1): RegionRow =
    RegionRow(if (id < 0) RegionId.of(line.points) else id, line, kind, if (height.isNaN) kind.usualHeight else height, material, isHeightGuessed = height.isNaN)
}

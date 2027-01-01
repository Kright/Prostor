package me.kright.prostor.region

/** @param shape cut along the border of the cell; its level is [[RegionHeights.water]]
 * @param isFountain a [[WaterKind.Basin]] where water leaps
 * @param tags  whatever else its source tells, for a program: nothing here reads them */
final case class RegionWater(id: Long, shape: GroundShape, kind: WaterKind, isFountain: Boolean = false, tags: Map[String, String] = Map.empty)


object RegionWater {
  /** [[Region.of]] cuts its bed into the ground, but for that of a stream and of a basin. A lake lies 1 m under the lowest ground in it, a river falls with the ground, and a sea lies at 0.
   *
   * @param id less than 0 for one that is made of its corners */
  def of(shape: GroundShape, kind: WaterKind = WaterKind.Lake, id: Long = -1): RegionWater = RegionWater(if (id < 0) RegionId.of(shape.outline) else id, shape, kind)

  /** a river, a canal or a stream along the middle of it
   *
   * @param width 0 for the usual one */
  def along(line: GroundLine, kind: WaterKind = WaterKind.River, width: Double = 0, id: Long = -1): RegionWater = {
    val wide = if (width > 0) width else kind.usualWidth
    require(wide > 0, s"a ${kind.toString.toLowerCase} along a line needs a width")

    of(GroundShape.of(line.toJts.buffer(wide / 2, 4).nn).head, kind, id)
  }
}

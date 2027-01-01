package me.kright.prostor.region

/** @param shape     cut along the border of the cell
 * @param wholeArea m² of all of it, in all cells
 * @param surface   null for what is usual of its kind
 * @param isBridge  it is a deck, whatever its kind; one of [[AreaKind.Bridge]] is in any case
 * @param layer     of the streets that it carries, 0 if it is not known or on the ground
 * @param bridge    of its streets, where they do not tell themselves
 * @param tags      whatever else its source tells, for a program: nothing here reads them */
final case class RegionArea(id: Long, shape: GroundShape, kind: AreaKind, wholeArea: Double, surface: StreetSurface | Null = null, isBridge: Boolean = false, layer: Int = 0, bridge: BridgeStructure | Null = null,
                      tags: Map[String, String] = Map.empty) {
  def surfaceOr(usual: StreetSurface): StreetSurface = {
    val told = surface
    if (told == null) usual else told
  }
}


object RegionArea {
  /** The larger lies under the smaller, whatever their order.
   *
   * @param surface null for the usual one
   * @param id      less than 0 for one that is made of its corners */
  def of(shape: GroundShape, kind: AreaKind, surface: StreetSurface | Null = null, id: Long = -1): RegionArea = RegionArea(if (id < 0) RegionId.of(shape.outline) else id, shape, kind, shape.area, surface)
}

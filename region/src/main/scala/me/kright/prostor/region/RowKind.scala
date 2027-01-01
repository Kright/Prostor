package me.kright.prostor.region

/** What stands along a line.
 *
 * @param usualHeight metres, where nobody tells it */
enum RowKind(val usualHeight: Double) derives CanEqual {
  case Trees extends RowKind(9)
  case Hedge extends RowKind(1.4)
  case Wall extends RowKind(1.8)
  case Fence extends RowKind(1.3)
  case CityWall extends RowKind(7)
  /** the ground is lower on its right */
  case RetainingWall extends RowKind(1.5)
  case GuardRail extends RowKind(0.8)
  /** the ground is lower on its right */
  case Cliff extends RowKind(4)
}

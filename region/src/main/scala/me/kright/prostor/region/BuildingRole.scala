package me.kright.prostor.region

/** What of a building shows beside its [[BuildingKind]]. */
enum BuildingRole derives CanEqual {
  /** to be defended: a castle, a gate, a wall of a town with its towers; also what is left of it */
  case Fort
  /** a castle that nobody had to defend, a manor */
  case Palace
  /** of a town hall or a museum, with small openings and no storeys */
  case Tower
  /** a chimney, a tank, a mast, however high */
  case Windowless
  /** doors side by side */
  case Garages
  /** two forms of a [[BuildingKind.Monument]]; another is a figure on its pedestal */
  case Obelisk, Column
}


object BuildingRole {
  given CanEqual[BuildingRole | Null, BuildingRole | Null] = CanEqual.derived
}

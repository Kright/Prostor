package me.kright.prostor.nature

/** what lies on top of the ground, for grip, a sound, dust */
enum GroundKind derives CanEqual {
  /** needles and old leaves under crowns */
  case Litter
  /** of a road or a path */
  case Dirt
  case Turf, Heath, Rock, Sand, Snow, Asphalt
}

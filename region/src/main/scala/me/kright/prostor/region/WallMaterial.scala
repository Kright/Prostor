package me.kright.prostor.region

/** What the walls of a house are seen to be of. */
enum WallMaterial derives CanEqual {
  case Brick, Stone
  /** beams with plaster between them */
  case Timbered
  /** plates of concrete, as high as a storey */
  case Panels
  case Glass
  /** sheets, as of a hall */
  case Metal
  /** polished: a sculpture as large as a house */
  case StainlessSteel
}


object WallMaterial {
  given CanEqual[WallMaterial | Null, WallMaterial | Null] = CanEqual.derived
}

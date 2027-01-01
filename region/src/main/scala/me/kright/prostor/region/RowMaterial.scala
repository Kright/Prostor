package me.kright.prostor.region

/** What a wall or a fence is of. */
enum RowMaterial derives CanEqual {
  case Brick, Stone, Concrete
  /** boards without a gap */
  case Boards
  /** wood that one looks through */
  case Rails
  case Metal
}


object RowMaterial {
  given CanEqual[RowMaterial | Null, RowMaterial | Null] = CanEqual.derived
}

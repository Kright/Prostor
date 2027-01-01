package me.kright.prostor.region

/** What a face of a [[HouseBody]] is. */
enum HouseSide derives CanEqual {
  case Wall
  /** of a wall, what is between the slopes of its roof */
  case Gable
  case Roof
  /** under the eaves that stand out, seen from the street */
  case Eaves
  /** the top of the wall around a flat roof, and its inner side */
  case Coping, Parapet
  /** under a part that hangs in the air */
  case Floor
}

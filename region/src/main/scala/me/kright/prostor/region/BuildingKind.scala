package me.kright.prostor.region

/** @param levelHeight from floor to floor, metres
 * @param usualLevels of one of which nothing is known */
enum BuildingKind(val levelHeight: Double, val usualLevels: Int) derives CanEqual {
  /** of one family, or a few beside each other */
  case House extends BuildingKind(2.9, 2)
  case Apartments extends BuildingKind(3.2, 5)
  /** offices, shops, hotels */
  case Commercial extends BuildingKind(3.7, 2)
  /** schools, town halls, museums, stations, palaces */
  case Civic extends BuildingKind(4, 3)
  case Church extends BuildingKind(5, 3)
  case Industrial extends BuildingKind(4.5, 1)
  /** a garage, a shed, what stands in a yard */
  case Shed extends BuildingKind(2.7, 1)
  case Greenhouse extends BuildingKind(3, 1)
  case Tower extends BuildingKind(4, 6)
  /** a roof on posts, open below */
  case Canopy extends BuildingKind(4, 1)
  /** An obelisk, a column, a statue on its pedestal, told as if it were a house: of stone or bronze, a few metres wide and often much higher, without a window, a door or a roof.
   * Its parts, if it has some, are its form from the pedestal up; one without parts is a foot and a height, and what stands on it is for who draws it. */
  case Monument extends BuildingKind(5, 1)

  /** Metres from the ground to the eaves of one of so many levels: its lowest floor lies half a metre over the ground. */
  def wallsOf(levels: Double): Double = levels * levelHeight + 0.5
}

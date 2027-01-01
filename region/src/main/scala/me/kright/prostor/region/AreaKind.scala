package me.kright.prostor.region

/** What the ground is, or for whom. */
enum AreaKind derives CanEqual {
  /** quarters: between their houses is what the program puts there */
  case Residential, Commercial
  /** works, depots, garages: asphalt and dirt between halls */
  case Industrial
  /** a building site, or where one is to be: bare earth and weeds */
  case Construction
  /** the ground of a railway, more than its tracks: old ballast, dirt, weeds */
  case Railway
  case Farmland, Meadow, Wood, Scrub, Rock, Wetland, Park, Cemetery, Grass, Garden, Sand
  /** paved, for feet: the square of a town, a street without cars told as an area */
  case Square
  /** carriageway as an area */
  case Roadway
  case Parking, Playground, Pitch, FlowerBed
  /** over the water */
  case Pier
  /** outline of a bridge, whose streets are lines in it */
  case Bridge
}

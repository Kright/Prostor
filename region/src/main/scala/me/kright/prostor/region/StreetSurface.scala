package me.kright.prostor.region

enum StreetSurface derives CanEqual {
  case Asphalt, Concrete
  /** cut stones, a hand wide */
  case Sett
  case PavingStones, Gravel, Dirt, Sand, Grass, Wood, Metal
}


object StreetSurface {
  given CanEqual[StreetSurface | Null, StreetSurface | Null] = CanEqual.derived
}

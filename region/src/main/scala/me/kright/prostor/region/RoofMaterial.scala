package me.kright.prostor.region

/** What a roof is laid with. */
enum RoofMaterial derives CanEqual {
  /** of red clay */
  case Tiles
  /** of grey clay or concrete */
  case DarkTiles
  case Slates
  /** of felt or wood, as in North America */
  case Shingles
  /** sheets of steel or zinc */
  case Metal
  case Copper, Gold, Glass, Grass, Thatch
  /** bare, painted or white with lime: people walk on it */
  case Concrete
  /** felt, foil or gravel of a flat roof */
  case Felt
}

package me.kright.prostor.region

/** What a bridge is carried by. */
enum BridgeStructure derives CanEqual {
  /** on thin piers */
  case Beams
  case StoneArches
  /** of steel or concrete */
  case Arches
}


object BridgeStructure {
  given CanEqual[BridgeStructure | Null, BridgeStructure | Null] = CanEqual.derived
}

package me.kright.prostor.region

enum LeafKind derives CanEqual {
  case Broad, Needles
}


object LeafKind {
  given CanEqual[LeafKind | Null, LeafKind | Null] = CanEqual.derived
}

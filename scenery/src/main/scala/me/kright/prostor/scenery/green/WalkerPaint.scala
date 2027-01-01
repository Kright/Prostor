package me.kright.prostor.scenery.green

/** Whose colour a face of a [[WalkerShape]] has: its own, or one of the clothes. Its number is the u of the vertices. */
enum WalkerPaint derives CanEqual {
  case Fixed, Coat, Trousers
}

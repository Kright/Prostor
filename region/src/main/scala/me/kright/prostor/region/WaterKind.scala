package me.kright.prostor.region

/** @param usualWidth of one that is told as a line, metres */
enum WaterKind(val usualWidth: Double) derives CanEqual {
  case Sea extends WaterKind(0)
  case Lake extends WaterKind(0)
  case River extends WaterKind(12)
  case Canal extends WaterKind(8)
  case Stream extends WaterKind(2)
  /** of stone, with a rim: a pool to swim in, the basin of a fountain */
  case Basin extends WaterKind(0)
}


object WaterKind {
  given CanEqual[WaterKind | Null, Null] = CanEqual.derived
}

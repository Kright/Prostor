package me.kright.prostor.scenery

/** How far from the eye, or from where it will be soon, cells of a [[Scenery]] are in each of their forms, metres. Beyond `far` several cells are one square, and so on, each to seven times its side. */
final case class SceneryReach(near: Double = 500, middle: Double = 2500, far: Double = 7000) derives CanEqual {
  require(near > 0 && middle > near && far > middle, s"cells are near to $near m, middle to $middle m and far to $far m")

  def times(factor: Double): SceneryReach = SceneryReach(near * factor, middle * factor, far * factor)
}

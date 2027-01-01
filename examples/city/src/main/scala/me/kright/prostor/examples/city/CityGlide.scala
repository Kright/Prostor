package me.kright.prostor.examples.city

import me.kright.gametools.mathutil.MathUtil

/** From one eye to another, softly, longer for a longer way. */
private[city] final class CityGlide(from: CityEye, to: CityEye) {
  private val seconds = Math.clamp(0.9 + 0.35 * Math.log1p((to.place - from.place).norm / 50), 1.0, 4.0)
  private var passed = 0.0

  def isOver: Boolean = passed >= seconds

  def next(dt: Double): CityEye = {
    passed = Math.min(seconds, passed + dt)
    if (isOver) to else from.mixed(to, MathUtil.smoothStep(0, 1, passed / seconds))
  }
}

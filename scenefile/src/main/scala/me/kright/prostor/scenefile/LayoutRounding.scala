package me.kright.prostor.scenefile

import me.kright.gametools.pga3d.Pga3dMotor

import java.math.{BigDecimal, MathContext}

/** of numbers that a hand or a program gives, so that a line is short and stays what it is when a thing is put where it stood */
private object LayoutRounding {
  private inline val inMetre = 1e4
  private inline val inRadian = 1e5
  private val ofScale = new MathContext(6)

  def metres(before: Double, now: Double): Double = if (Math.abs(now - before) < 0.5 / inMetre) before else rounded(now, inMetre)

  /** of a side, that never comes to nothing */
  def size(before: Double, now: Double): Double = if (now > 0) Math.max(metres(before, now), 1 / inMetre) else now

  /** half a turn is always to the right, never now -π and now π */
  def radians(angle: Double): Double = {
    val near = rounded(angle, inRadian)
    if (near == -rounded(Math.PI, inRadian)) -near else near
  }

  def scale(before: Double, now: Double): Double =
    if (Math.abs(now / before - 1) < 5e-7) before else if (LayoutChecks.isFinite(now)) new BigDecimal(now, ofScale).doubleValue else now

  def isTurnSame(before: Pga3dMotor, now: Pga3dMotor): Boolean = {
    val most = 0.5 / inRadian
    (before.axisX - now.axisX).norm < most && (before.axisY - now.axisY).norm < most && (before.axisZ - now.axisZ).norm < most
  }

  /** a zero has no sign */
  private def rounded(value: Double, inOne: Double): Double = Math.rint(value * inOne) / inOne + 0.0
}

package me.kright.prostor.scenefile

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.LinearColor

private object LayoutChecks {
  /** metres: of what is farther away a scene cannot tell */
  private inline val farthest = 2147483648.0

  inline def check(inline isRight: Boolean)(inline problem: String): Unit = if (!isRight) throw new IllegalArgumentException(problem)

  def isNear(point: Pga3dPoint): Boolean = Math.abs(point.x) < farthest && Math.abs(point.y) < farthest && Math.abs(point.z) < farthest

  def isFinite(value: Double): Boolean = Math.abs(value) < Double.PositiveInfinity

  def isAboveZero(value: Double): Boolean = value > 0 && isFinite(value)

  def isShare(value: Double | Null): Boolean = value == null || value >= 0 && value <= 1

  def isLight(color: LinearColor | Null): Boolean = color == null || color.r >= 0 && color.g >= 0 && color.b >= 0 && isFinite(color.r + color.g + color.b)

  /** a path of one machine */
  def isWhole(file: String): Boolean = file.startsWith("/") || (file.length > 1 && file.charAt(1) == ':')
}

package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.Pga3dVector

import scala.collection.immutable.ArraySeq

/** The figures of a gear, drawn as those of the dials of the [[Roadster]] are, of convex pieces: x to the right and y up from the lower left corner, as shares of the height. */
private object GearFigures {
  val width = 0.58
  private val stroke = 0.15
  private val half = stroke / 2

  /** each piece counter-clockwise */
  def of(gear: Char): ArraySeq[ArraySeq[Pga3dVector]] = gear match {
    case '1' => line(at(0.4, 0), at(0.4, 1)) ++ line(at(0.1, 0.72), at(0.38, 0.93))
    case '2' => line(arc(0.29, 0.71, from = 170, to = -38) :+ at(0.066, half)*) ++ line(at(0, half), at(0.56, half))
    case '3' => line(arc(0.28, 0.725, from = 165, to = -90, radius = 0.2)*) ++ line(arc(0.28, half + turn, from = 90, to = -165)*)
    case '4' => line(at(0.33, 1), at(0.11, 0.27), at(0.58, 0.27)) ++ line(at(0.41, 0), at(0.41, 0.46))
    case '5' => line(at(0.51, 1 - half), at(0.13, 1 - half), at(0.1, 0.42)) ++ line(arc(0.28, half + turn, from = 142, to = -160)*)
    case '6' => line(at(0.42, 1) +: arc(0.29, half + turn, from = 152, to = 512)*)
    case 'N' => line(at(half, 0), at(half, 1)) ++ line(at(width - half, 0), at(width - half, 1)) :+ slant(top = 0, bottom = width - stroke, from = 1)
    case 'R' => line(at(half, 0), at(half, 1)) ++ line(ArraySeq(at(half, 1 - half)) ++ arc(0.3, 0.72, from = 90, to = -90, radius = 1 - half - 0.72) :+ at(half, 0.515)*) :+
      slant(top = 0.23, bottom = width - stroke, from = 0.5)
  }

  /** the radius of a round part, along the middle of its stroke */
  private val turn = 0.215

  private def at(x: Double, y: Double): Pga3dVector = Pga3dVector(x, y, 0)

  /** between two level lines, `from` this high down to 0 */
  private def slant(top: Double, bottom: Double, from: Double): ArraySeq[Pga3dVector] =
    ArraySeq(at(top, from), at(bottom, 0), at(bottom + stroke, 0), at(top + stroke, from))

  /** degrees from the right hand side up; it goes clockwise when `to` is less */
  private def arc(x: Double, y: Double, from: Double, to: Double, radius: Double = turn): ArraySeq[Pga3dVector] = {
    val steps = Math.ceil(Math.abs(to - from) / 12).toInt
    ArraySeq.tabulate(steps + 1) { i =>
      val angle = Math.toRadians(from + (to - from) * i / steps)
      at(x + radius * Math.cos(angle), y + radius * Math.sin(angle))
    }
  }

  /** a stroke along these points, mitred where it bends */
  private def line(points: Pga3dVector*): ArraySeq[ArraySeq[Pga3dVector]] = {
    val sides = points.indices.map { i =>
      val before = if (i > 0) leftOf(points(i - 1), points(i)) else leftOf(points(i), points(i + 1))
      val after = if (i + 1 < points.size) leftOf(points(i), points(i + 1)) else before
      (before + after) * (half / (1 + before.antiDotI(after)))
    }
    ArraySeq.tabulate(points.size - 1)(i => ArraySeq(points(i) - sides(i), points(i + 1) - sides(i + 1), points(i + 1) + sides(i + 1), points(i) + sides(i)))
  }

  private def leftOf(from: Pga3dVector, to: Pga3dVector): Pga3dVector = {
    val along = (to - from).normalizedByNorm
    at(-along.y, along.x)
  }
}

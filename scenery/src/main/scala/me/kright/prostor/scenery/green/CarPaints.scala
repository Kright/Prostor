package me.kright.prostor.scenery.green

import me.kright.prostor.model.LinearColor

import scala.collection.immutable.ArraySeq

/** Colours of cars, as many as streets have of them. A car tells its own by its scale, so one model serves all: 1.5 % longer at most. After these numbers come those of [[Livery]]. */
object CarPaints {
  val colors: ArraySeq[LinearColor] = ArraySeq(
    LinearColor(0.62, 0.62, 0.60), LinearColor(0.58, 0.58, 0.57), LinearColor(0.55, 0.54, 0.50), LinearColor(0.33, 0.34, 0.35), LinearColor(0.27, 0.28, 0.29), LinearColor(0.12, 0.125, 0.13),
    LinearColor(0.075, 0.08, 0.085), LinearColor(0.05, 0.053, 0.057), LinearColor(0.012, 0.012, 0.013), LinearColor(0.015, 0.015, 0.017), LinearColor(0.01, 0.01, 0.01), LinearColor(0.018, 0.035, 0.09),
    LinearColor(0.03, 0.09, 0.22), LinearColor(0.33, 0.018, 0.015), LinearColor(0.12, 0.012, 0.015), LinearColor(0.16, 0.14, 0.10))

  inline val steps = 2048

  def scaleOf(color: Int): Double = 1 + color.toDouble / steps
}

package me.kright.prostor.scenery

import me.kright.prostor.model.LinearColor
import me.kright.prostor.scenery.green.CarPaints

/** Paints of buses and trams, a body and a band under and over the windows. Which place has which: [[TrafficCustom]]. */
enum Livery(val body: LinearColor, val band: LinearColor) derives CanEqual {
  case Red extends Livery(LinearColor(0.30, 0.030, 0.026), LinearColor(0.24, 0.024, 0.022))
  case RedCream extends Livery(LinearColor(0.27, 0.032, 0.026), LinearColor(0.56, 0.50, 0.37))
  case RedWhite extends Livery(LinearColor(0.29, 0.034, 0.032), LinearColor(0.58, 0.58, 0.57))
  case WhiteRed extends Livery(LinearColor(0.58, 0.58, 0.56), LinearColor(0.28, 0.034, 0.032))
  case WhiteBlue extends Livery(LinearColor(0.58, 0.60, 0.61), LinearColor(0.015, 0.07, 0.30))
  case WhiteGreen extends Livery(LinearColor(0.57, 0.58, 0.55), LinearColor(0.035, 0.17, 0.06))
  case BlueWhite extends Livery(LinearColor(0.025, 0.10, 0.32), LinearColor(0.56, 0.58, 0.60))
  case LightBlue extends Livery(LinearColor(0.07, 0.24, 0.42), LinearColor(0.55, 0.57, 0.58))
  case GreenCream extends Livery(LinearColor(0.035, 0.13, 0.055), LinearColor(0.52, 0.49, 0.36))
  case Yellow extends Livery(LinearColor(0.60, 0.36, 0.03), LinearColor(0.50, 0.30, 0.03))
  case YellowWhite extends Livery(LinearColor(0.58, 0.35, 0.03), LinearColor(0.57, 0.57, 0.54))
  case Orange extends Livery(LinearColor(0.50, 0.17, 0.025), LinearColor(0.56, 0.54, 0.48))
  case Silver extends Livery(LinearColor(0.36, 0.38, 0.39), LinearColor(0.03, 0.16, 0.17))

  /** of a stand, by which [[ThingMaterial]] finds it: [[CarPaints]] */
  val scale: Double = CarPaints.scaleOf(CarPaints.colors.length + ordinal)
}

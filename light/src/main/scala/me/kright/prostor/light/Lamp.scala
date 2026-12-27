package me.kright.prostor.light

/** What shines, without a place: a thousand posts have one lamp.
 *
 * @param reach where its light on things has come smoothly to nothing; the lamp itself is seen from any distance */
final case class Lamp(beam: Beam, color: LampColor, reach: Double) derives CanEqual {
  require(reach >= 0 && reach < Double.PositiveInfinity, s"the reach of a lamp is $reach")

  /** lux on what faces it so many metres away in its brightest direction */
  def luxAt(metres: Double): Double = {
    val part = Math.min(metres / reach, 1)
    beam.candela * (1 - part * part * part * part) * (1 - part * part * part * part) / (metres * metres)
  }
}


object Lamp {
  /** it reaches as far as its brightest direction gives 1 lux */
  def apply(beam: Beam, color: LampColor = LampColor.white): Lamp = Lamp(beam, color, reach = Math.sqrt(beam.candela))
}

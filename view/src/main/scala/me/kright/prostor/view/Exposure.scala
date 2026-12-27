package me.kright.prostor.view

/** An exposure is a factor per cd/m²: 1 / exposure is the luminance that becomes the white of the screen. EV100 is what light meters show,
 * one more for twice the light. */
object Exposure {
  private inline val nitsAtZeroEv = 1.2

  def ofEv100(ev: Double): Double = 1.0 / (nitsAtZeroEv * Math.pow(2.0, ev))

  def ev100(exposure: Double): Double = -Math.log(nitsAtZeroEv * exposure) / Math.log(2.0)
}

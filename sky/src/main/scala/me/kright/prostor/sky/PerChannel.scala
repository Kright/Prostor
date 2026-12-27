package me.kright.prostor.sky

import me.kright.prostor.view.Illuminance

/** A number for each of the linear primaries of Rec. 709. */
final case class PerChannel(r: Double, g: Double, b: Double) derives CanEqual {
  def *(times: Double): PerChannel = PerChannel(r * times, g * times, b * times)

  def +(other: PerChannel): PerChannel = PerChannel(r + other.r, g + other.g, b + other.b)
}


object PerChannel {
  val zero: PerChannel = PerChannel(0, 0, 0)

  def apply(light: Illuminance): PerChannel = PerChannel(light.r, light.g, light.b)
}

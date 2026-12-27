package me.kright.prostor.sky

/** What fills the air and thins out evenly with height.
 *
 * @param scattering  per metre at the height of zero
 * @param absorption  per metre at the height of zero
 * @param scaleHeight in which the density falls 2.718 times
 * @param forward     the mean cosine of the angle light is turned by, `g`: 0 for molecules, towards 1 for grains */
final case class AirLayer(scattering: PerChannel, absorption: PerChannel, scaleHeight: Double, forward: Double) derives CanEqual {
  require(scaleHeight > 0 && Math.abs(forward) < 1, s"a layer of air falls with height and forward is a cosine: $this")

  val extinction: PerChannel = scattering + absorption
}


object AirLayer {
  /** @param extinction of green, per metre */
  def haze(extinction: Double, scaleHeight: Double): AirLayer = {
    // Ångström's exponent of 1 over the wavelengths the three channels stand for
    val color = PerChannel(0.86, 1, 1.14) * extinction
    AirLayer(scattering = color * 0.9, absorption = color * 0.1, scaleHeight, forward = 0.8)
  }

  /** drops of water: they take nothing away and have no colour
   *
   * @param extinction per metre */
  def fog(extinction: Double, scaleHeight: Double): AirLayer = {
    AirLayer(scattering = PerChannel(1, 1, 1) * extinction, absorption = PerChannel.zero, scaleHeight, forward = 0.85)
  }
}

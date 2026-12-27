package me.kright.prostor.sky

import me.kright.prostor.view.{Illuminance, Radiance}

/** All that a sky is computed from but for where the sun and the moon stand.
 *
 * @param airHeight  where the air ends
 * @param refractivity n − 1 of the air on the ground, in green light: it lifts what stands low; 0 bends no light
 * @param ground     the share of light it sends back
 * @param sunlight   above the air, on a surface that faces the sun
 * @param sunRadius  seen from the ground, radians
 * @param moonlight  of a full moon, like [[sunlight]]
 * @param nightLight the glow of the upper air and the stars, all together, spread evenly over the sky */
final case class Planet(radius: Double,
                        airHeight: Double,
                        refractivity: Double,
                        molecules: AirLayer,
                        haze: AirLayer,
                        fog: AirLayer,
                        ozone: OzoneLayer,
                        ground: PerChannel,
                        sunlight: Illuminance,
                        sunRadius: Double,
                        moonlight: Illuminance,
                        moonRadius: Double,
                        nightLight: Radiance) derives CanEqual {
  /** Without fog black things on the horizon are seen for `visibility` metres at the height of zero: 2 % of contrast is left there
   * (Koschmieder). Molecules alone let see for 275 km. */
  def hazy(visibility: Double, scaleHeight: Double = haze.scaleHeight): Planet = {
    copy(haze = AirLayer.haze(Planet.extinctionFor(visibility, molecules.extinction.g), scaleHeight), fog = Planet.noFog)
  }

  /** the same for all together with a fog that thins out with height */
  def foggy(visibility: Double, scaleHeight: Double): Planet = {
    copy(fog = AirLayer.fog(Planet.extinctionFor(visibility, molecules.extinction.g + haze.extinction.g), scaleHeight))
  }
}


object Planet {
  private val noFog = AirLayer.fog(extinction = 0, scaleHeight = 100)

  /** A clear day, seen for 60 km. The coefficients of the air and the ozone are fitted to a spectrum: `sky/DESIGN.md`. */
  val earth: Planet = Planet(
    radius = 6_371_000,
    airHeight = 100_000,
    refractivity = 2.78e-4,
    molecules = AirLayer(PerChannel(6.6e-6, 14.2e-6, 32.5e-6), absorption = PerChannel.zero, scaleHeight = 8000, forward = 0),
    haze = AirLayer.haze(extinction = 0, scaleHeight = 1200),
    fog = noFog,
    ozone = OzoneLayer(PerChannel(2.4e-6, 1.7e-6, 0), middle = 25_000, halfWidth = 15_000),
    ground = PerChannel(0.3, 0.3, 0.3),
    sunlight = Illuminance(144_800, 129_500, 127_000),
    sunRadius = 0.00465,
    moonlight = Illuminance(0.394, 0.306, 0.240),
    moonRadius = 0.00452,
    nightLight = Radiance(2.0e-4, 1.7e-4, 1.2e-4)).hazy(visibility = 60_000)

  /** per metre of green light, besides what is there already */
  private def extinctionFor(visibility: Double, already: Double): Double = {
    require(visibility > 0, s"a visibility of $visibility m")
    Math.max(-Math.log(0.02) / visibility - already, 0.0)
  }
}

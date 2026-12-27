package me.kright.prostor.editor

import me.kright.prostor.engine.{AppEye, ProstorApp}
import me.kright.prostor.view.Illuminance
import me.kright.prostor.tone.LightColor
import me.kright.prostor.sky.{EarthSky, Heavens, PerChannel, Planet}

/** The hour over a model that is looked at. The exposure and the white are those of a grey card that lies there, whatever is in the picture: a dark model is not made grey by it,
 * nor a white one, and the slab is grey in the morning too. */
private[editor] final class ModelLight(app: ProstorApp, eye: AppEye, sky: EarthSky) {
  private var known = ModelLight.first
  private val white = new LightColor

  /** 12 when the sun is at its highest; while it shines */
  def hour: Double = known

  def hour_=(hour: Double): Unit = {
    known = Math.clamp(hour, ModelLight.earliest.toDouble, ModelLight.latest.toDouble)
    sky.heavens = ModelLight.heavensAt(known)
  }

  def hourText: String = SkyFields.hourText(known)

  /** after `nextFrame`, before `draw` */
  def follow(): Unit = {
    eye.follow()
    val sun = sky.lights(0)
    val fromAbove = Math.max(sun.towards.y, 0)
    val bright = 0.2126 * sun.illuminance.r + 0.7152 * sun.illuminance.g + 0.0722 * sun.illuminance.b
    def onCard(ofSun: Double, ofSky: Double): Double = ofSun * fromAbove + bright * ofSky
    val lux = onCard(bright, ModelLight.skyShare)
    white.set(Illuminance(onCard(sun.illuminance.r, ModelLight.skyR), onCard(sun.illuminance.g, ModelLight.skyG), onCard(sun.illuminance.b, ModelLight.skyB)))
    eye.tone.white = white
    app.exposure = Math.PI / lux
  }
}


private[editor] object ModelLight {
  /** the share of light that the slab sends back, of each colour: as paper that is a little grey */
  inline val groundGrey = 0.4
  inline val first = 10.0
  /** the sun is some degrees over the horizon */
  inline val earliest = 6.0f
  inline val latest = 18.0f
  /** what a clear sky gives to the ground, of the light of the sun on what faces it */
  private inline val skyShare = 0.25
  private inline val skyR = 0.22
  private inline val skyG = 0.25
  private inline val skyB = 0.34

  /** in the middle of a summer */
  def heavensAt(hour: Double): Heavens = Heavens.over(latitude = 0.8, dayOfYear = 172, solarHour = hour)

  /** clear air over a ground that is as the slab up to the horizon */
  def newSky: EarthSky = new EarthSky(heavensAt(first), Planet.earth.copy(ground = PerChannel(groundGrey, groundGrey, groundGrey)))
}

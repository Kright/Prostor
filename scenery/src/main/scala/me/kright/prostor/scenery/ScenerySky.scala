package me.kright.prostor.scenery

import me.kright.prostor.engine.{AppEye, EyeSettings}
import me.kright.prostor.region.GeoPoint
import me.kright.prostor.sky.{Clouds, EarthSky, Planet, SkyClock}
import me.kright.prostor.tone.LightColor
import me.kright.prostor.view.{Environment, Illuminance}

/** The sky over a place by the hour of its sun: an [[EarthSky]] with the light of the town in its haze at night. The haze hides what of a [[Scenery]] is not there yet.
 *
 * @param startPlace      null for the equator
 * @param dayOfYear       1 to 366
 * @param cloudCover      0 to 1, how much of the sky they cover
 * @param startVisibility metres that one sees by the sea, far enough for hills and so that what is far is seen to be far */
final class ScenerySky(startPlace: GeoPoint | Null, startHour: Double = 12, dayOfYear: Int = 172, cloudCover: Double = 0.12, startVisibility: Double = 50_000) {
  private var placeNow = startPlace
  private var seenNow = startVisibility
  private var nightOfEye = Double.NaN
  /** metres, once all is there */
  var visibility: Double = startVisibility

  /** its hour and its day; it stands until it is given a `pace`, seconds of the sky in one second */
  val clock: SkyClock = new SkyClock(ScenerySky.latitudeOf(startPlace), dayOfYear, startHour, pace = 0)
  val earth: EarthSky = new EarthSky(clock, Planet.earth.hazy(startVisibility), clouds = ScenerySky.cloudsOf(cloudCover))
  private val glow = new SceneryGlow(earth)

  /** for the app */
  def environment: Environment = glow

  /** 12 is when the sun is at its highest */
  def hour: Double = clock.solarHour
  def hour_=(hour: Double): Unit = clock.solarHour = hour

  /** of the year */
  def day: Int = clock.dayOfYear
  def day_=(day: Int): Unit = clock.dayOfYear = day

  def place: GeoPoint | Null = placeNow

  def place_=(place: GeoPoint | Null): Unit = {
    placeNow = place
    clock.latitude = ScenerySky.latitudeOf(place)
  }

  def cover: Double = earth.clouds.nn.cover

  def cover_=(share: Double): Unit = earth.clouds = ScenerySky.cloudsOf(share)

  /** 0 by day, 1 at night: for windows and lamps */
  def night: Double = ScenerySky.nightBy(earth.heavens.sun.y)

  /** Once a frame, in place of `eye.follow()` and before `scenery.follow`: the eye sees by the light of this sky and as one does at this hour, in the settings of its app, and the scenery gets the hour.
   * The haze hides at once what is not there yet, and clears within some seconds.
   *
   * @param scenery null for none yet */
  def follow(eye: AppEye, scenery: Scenery | Null): Unit = {
    val app = eye.app
    if (!(Math.abs(night - nightOfEye) < 0.02)) {
      nightOfEye = night
      app.settings = app.settings.copy(eye = this.eye(app.settings.eye))
    }
    eye.light = light
    eye.follow()
    follow(scenery, app.dt)
  }

  /** The same for a program that sets its eye itself, by [[light]] and [[eye]] or by its own. */
  def follow(scenery: Scenery | Null, dt: Double): Unit = {
    earth.advance(dt)
    glow.nits = SceneryGlow.of(if (scenery == null) 0 else scenery.homes, night)
    val made = if (scenery == null) 0 else scenery.madeTo
    val now = Math.min(Math.min(visibility, Math.max(made, ScenerySky.leastVisibility)), seenNow * Math.exp(dt * ScenerySky.clearing))
    if (now != seenNow) {
      seenNow = now
      earth.planet = Planet.earth.hazy(now)
    }
    if (scenery != null) scenery.hour = hour
  }

  /** For `AppEye.light`, all that falls on a white card: a green land under a blue sky has no colour by which it could be measured, and all would look pink. Null when the sun is down. */
  def light: LightColor | Null = {
    val up = earth.heavens.sun.y
    if (up < 0.02) null else {
      val sun = earth.lights.headOption.fold(Illuminance(0, 0, 0))(_.illuminance)
      val ofSky = ScenerySky.skylight * Math.sqrt(up)
      LightColor.of(Illuminance(sun.r * up + ofSky * 0.75, sun.g * up + ofSky, sun.b * up + ofSky * 1.45))
    }
  }

  /** How an eye sees at this hour. By day a white card is nearly white to it, for an evening is to stay warm; by night lamps stay orange, and a street under them is not burnt out among dark roofs. */
  def eye(usual: EyeSettings): EyeSettings = usual.copy(leastNits = ScenerySky.leastNits, brightBias = 0.2 * night, colorShare = 0.8 * (1 - night))
}


object ScenerySky {
  /** lux of a clear sky without its sun, at noon in the tropics */
  private inline val skylight = 18_000.0
  /** the height of the sun, as a sine, under which lamps begin to be lit */
  private inline val lampsAt = 0.06
  /** cd/m²: with less street lamps burn out, with more a night is black */
  private inline val leastNits = 0.02
  /** metres, before anything is there: with 3000 the town itself is brown and dull, with 12 000 its edge is seen */
  private inline val leastVisibility = 6000.0
  /** a second, as a power of e */
  private inline val clearing = 1.0

  /** How dark it is, 0 by day and 1 at night, for all that is lit in a town.
   *
   * @param sun its height, as a sine */
  def nightBy(sun: Double): Double = Math.clamp((lampsAt - sun) / 0.12, 0.0, 1.0)

  private def latitudeOf(place: GeoPoint | Null): Double = if (place == null) 0 else place.latitude

  private def cloudsOf(cover: Double): Clouds = if (cover <= 0) Clouds.none else Clouds(cover = cover, base = 1500, thickness = 700)
}

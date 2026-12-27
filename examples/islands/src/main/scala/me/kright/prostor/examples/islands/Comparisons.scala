package me.kright.prostor.examples.islands

import me.kright.prostor.engine.{AppSettings, ProstorApp}
import me.kright.prostor.light.{LightSettings, ShadowFilter}
import me.kright.prostor.sky.{Clouds, EarthSky}
import me.kright.prostor.vulkan.VulkanSignal

import scala.collection.immutable.ArraySeq

/** What of the picture can be switched while one looks, and what the frame takes in each way. The times of the ways of one thing are kept beside each other until something else is changed. */
final class Comparisons(app: ProstorApp, game: IslandsGame, sky: EarthSky) {
  private var hiddenClouds = IslandsGame.clouds

  val shadows: Comparison = new Comparison("shadows", "of the sun, of the moon and of the lamps", ArraySeq("off", "hard", "soft"))(() => {
    val light = app.settings.light
    if (light.sun == null) 0 else if (light.sun.filter == ShadowFilter.Hardware) 1 else 2
  })(way => app.settings = app.settings.copy(light = way match {
    case 0 => LightSettings(sun = null, lamps = null, precise = null)
    case 1 => LightSettings().withFilter(ShadowFilter.Hardware)
    case _ => LightSettings()
  }))

  val clouds: Comparison = new Comparison("clouds", "the low ones have a volume and shadows", ArraySeq("off", "on"))(() => if (sky.clouds.nn == Clouds.none) 0 else 1)(way =>
    if (way == 1) sky.clouds = hiddenClouds
    else {
      hiddenClouds = sky.clouds.nn
      sky.clouds = Clouds.none
    })

  val stars: Comparison = new Comparison("stars", "how a star goes over the pixels: from one to the next at once, or smoothly", ArraySeq("one pixel", "flowing"))(
    () => if (sky.starsFlow) 1 else 0)(way => sky.starsFlow = way == 1)

  val twinkling: Comparison = new Comparison("twinkling", "of the stars, by the air: more the lower they stand", ArraySeq("off", "as in nature", "twice that"))(
    () => if (sky.twinkle == 0) 0 else if (sky.twinkle == 1) 1 else if (sky.twinkle == 2) 2 else -1)(way => sky.twinkle = way)

  val glare: Comparison = ofSettings("bloom", "the glare of bright lights", ArraySeq("off" -> 0.0, "as in an eye" -> 1.0, "ten times that" -> 10.0))(_.eye.glare)(
    (settings, glare) => settings.copy(eye = settings.eye.copy(glare = glare)))

  val eye: Comparison = new Comparison("eye adaptation", "whether it gets used to the dark, as an eye does in some minutes", ArraySeq("as by day", "as by night"))(
    () => if (game.opensEye) 1 else 0)(way => game.opensEye = way == 1)

  val edges: Comparison = ofSettings("MSAA", "samples of a pixel: edges without teeth",
    app.limits.samples(app.settings.color).map(samples => (if (samples == 1) "off" else s"${samples}x") -> samples))(_.samples)((settings, samples) => settings.copy(samples = samples))

  val size: Comparison = ofSettings("render scale", "of the picture for that of the window, along a side", ArraySeq("50 %" -> 0.5, "70 %" -> 0.7, "100 %" -> 1.0, "150 %" -> 1.5))(
    _.scale)((settings, scale) => settings.copy(scale = scale))

  /** only where [[offersHdr]] */
  val display: Comparison = {
    val window = app.windows(0)
    new Comparison("display", "with HDR the sun and lamps are brighter than white paper", ArraySeq("SDR", "HDR"))(() => if (app.settings.screen(window.display).signal.isHdr) 1 else 0)(way =>
      app.settings = app.settings.withScreen(window.display, app.settings.screen(window.display).sent(if (way == 1) VulkanSignal.Hdr10 else VulkanSignal.Srgb8)))
  }

  /** whether the system takes HDR for the window where it is now; without one there is nobody to refuse */
  def offersHdr: Boolean = {
    val surface = app.windows(0).surface
    surface == null || surface.offered.contains(VulkanSignal.Hdr10)
  }

  /** only where there is no [[raysRefusal]] */
  val reflections: Comparison = ofSettings("ray tracing", "reflections in the lacquer of the plane, 4 % of the light and more aslant: look at a wing from below, by the right button and the wheel", ArraySeq("off" -> 0, "on" -> 1))(
    _.rays.perPixel)((settings, perPixel) => settings.copy(rays = settings.rays.copy(perPixel = perPixel)))

  val skin: Comparison = new Comparison("its skin", "what the plane is covered with", ArraySeq("lacquer", "polished metal"))(() => game.skin.ordinal)(way => game.skin = PlaneSkin.fromOrdinal(way))

  /** why this card has no rays */
  def raysRefusal: String | Null = {
    val rays = app.rays
    if (rays == null) "the app is made without" else rays.refusal
  }

  private val all = ArraySeq(reflections, skin, shadows, clouds, stars, twinkling, glare, eye, edges, size, display)
  private val before = all.map(_.chosen()).toArray
  private var knownSettings = app.settings
  private var countedNumber = 0L
  /** ms, NaN while the frames are not those of the last change yet */
  private var mean = Double.NaN
  /** seconds since the last change */
  private var settled = 0.0

  /** the picture is another one */
  def forget(): Unit = {
    all.foreach(_.forget())
    mean = Double.NaN
    settled = 0
  }

  /** once a frame, between `nextFrame` and `draw` */
  def measure(): Unit = {
    followChanges()
    settled += app.dt
    if (app.isChanging || app.loading.isGoingOn) settled = 0
    val frame = app.frames.history.completed
    if (settled > Comparisons.waits && frame != null && frame.number != countedNumber && frame.gpuNs >= 0) {
      countedNumber = frame.number
      val now = frame.gpuNs * 1e-6
      mean = if (mean.isNaN) now else mean + (now - mean) * (1 - Math.exp(-2 * app.dt))
      var i = 0
      while (i < before.length) {
        if (before(i) >= 0) all(i).times(before(i)) = mean
        i += 1
      }
    }
  }

  private def followChanges(): Unit = {
    var changed = -1
    var i = 0
    while (i < before.length) {
      val way = all(i).chosen()
      if (way != before(i)) {
        changed = i
        before(i) = way
      }
      i += 1
    }
    val settings = app.settings
    val isOther = changed < 0 && settings != knownSettings
    knownSettings = settings
    if (changed >= 0 || isOther) {
      mean = Double.NaN
      settled = 0
      for (i <- all.indices if i != changed) all(i).forget()
    }
  }

  private def ofSettings[T](name: String, hint: String, ways: ArraySeq[(String, T)])(of: AppSettings => T)(change: (AppSettings, T) => AppSettings)(using CanEqual[T, T]): Comparison =
    new Comparison(name, hint, ways.map(_._1))(() => ways.indexWhere(_._2 == of(app.settings)))(way => app.settings = change(app.settings, ways(way)._2))
}


private object Comparisons {
  /** seconds till the card tells of frames after a change */
  private inline val waits = 0.5
}

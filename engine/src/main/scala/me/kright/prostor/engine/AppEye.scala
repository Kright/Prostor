package me.kright.prostor.engine

import me.kright.prostor.view.DirectionalLight
import me.kright.prostor.tone.{EyeAdaptation, EyeGlare, EyeTone, Glare, LightColor, Meter}

import scala.collection.immutable.ArraySeq

/** The picture of an app as an eye sees it: glare, the colours of day and night, and an exposure that comes to the light by [[follow]], at once at the
 * start and after a [[jump]]. What a player may choose of it is `app.settings.eye`; the rest is set here. Closed with the app. */
final class AppEye(val app: ProstorApp) {
  import app.given

  val adaptation: EyeAdaptation = new EyeAdaptation
  val glare: Glare = app.scope(new Glare(app.glsl))
  val tone: EyeTone = app.scope(new EyeTone(app.glsl, glare))
  val meter: Meter = app.scope(new Meter(app.glsl, glare))
  app.canvas.tone = tone
  app.canvas.meter = meter

  /** The colour of the light, if the program knows it: of all that falls on a white card, not of the sun alone. Null for what the [[meter]] finds in the picture. */
  var light: LightColor | Null = null

  /** Of `eye.leastNits` of the settings: under 1 the eye gets used to less light than they say, for a program that opens it as the night comes and leaves the number of the player alone. */
  var leastShare = 1.0

  /** by day the first measure does, in the dark the first may tell only that it is dark */
  private var isJumping = true

  /** A cut: another place or another hour, "start anew" after a night. The eye is used to the light there at once, and not in seconds in which the picture is white or black.
   * What windows show stays for the frame or two in which it looks. In a turn whose `draw` shows the new place; before or after [[follow]]. */
  def jump(): Unit = {
    // in each frame of a key held down a new place would be measured, and none be seen
    if (!isJumping) lookAnew()
    isJumping = true
    app.canvas.keepsShown = true
  }

  /** Takes the settings and sets the exposure of this frame: after `nextFrame`, before `draw`. */
  def follow(): Unit = {
    val settings = app.drawnSettings.eye
    glare.strength = settings.glare
    if (glare.eye.age != settings.age || glare.eye.pigmentation != settings.pigmentation) glare.eye = EyeGlare(settings.age, settings.pigmentation)
    tone.hidesBands = app.drawnSettings.hidesBands
    tone.highlightsFrom = settings.highlightsFrom
    adaptation.toLight = settings.toLight
    adaptation.toDark = settings.toDark
    adaptation.slowWithin = settings.slowWithin
    adaptation.leastNits = settings.leastNits * leastShare
    adaptation.dayRise = settings.dayRise
    meter.brightBias = settings.brightBias
    adaptation.fieldNits = AppEye.fieldUnder(app.environment.lights)
    adaptation.toColor = settings.toColor
    adaptation.colorShare = settings.colorShare
    if (isJumping && (app.canvas.meter eq meter)) land() else app.exposure = adaptation.follow(app.canvas.nits, app.dt, meter.spread)

    val known = light
    meter.readsColor = settings.colorShare > 0 && known == null
    tone.white = adaptation.followColor(if (known == null) meter.color else known, app.dt)
  }

  /** The first light after a jump, of the frame before this one. A picture that was much too dark for it has lost what is dark in it: then the next frame is asked again. */
  private def land(): Unit = {
    val (before, seen) = (app.exposure, meter.await())
    app.exposure = adaptation.follow(seen, app.dt, meter.spread)
    isJumping = seen <= 0 || app.exposure > AppEye.mostLost * before
    if (isJumping) lookAnew()
  }

  private def lookAnew(): Unit = {
    meter.forget()
    adaptation.jump()
    app.canvas.keepsShown = true
  }
}


private object AppEye {
  /** Of the grey that is right the least number of half precision is 1/47 000, of what is 16 times too dark 1/3000. */
  private inline val mostLost = 16.0

  /** What a field reads by the sun and the sky, as far as the sun tells: the light of a clear sky on the ground is 0.22 to 0.32 of that of the sun on what faces it, from 4° to 55° */
  def fieldUnder(lights: ArraySeq[DirectionalLight]): Double = {
    var lux = 0.0
    var i = 0
    while (i < lights.length) {
      val light = lights(i)
      lux += light.illuminance.luminance * (Math.max(light.towards.y, 0.0) + 0.28)
      i += 1
    }
    Math.clamp(0.035 * lux, 200.0, 4000.0)
  }
}

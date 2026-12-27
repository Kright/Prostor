package me.kright.prostor.tone

import me.kright.prostor.view.Exposure

/**
 * An eye that gets used to the light before it, quicker to more of it than to less. Plain numbers, no device: a program calls [[follow]] once a frame and
 * gives the exposure to the picture, or does not. In 1 s it comes to the same at any number of frames. All may be set between two frames. With a [[colorShare]] it
 * gets used to the colour of light too, by [[followColor]]. */
final class EyeAdaptation {
  private var currentDayTone = 0.18
  private var currentNightFall = 0.2
  private var currentDayRise = 0.0
  private var currentToLight = 0.7
  private var currentToDark = 4.0
  private var currentSlowWithin = 2.0
  private var currentLeastNits = 1e-5
  private var currentColorShare = 0.0
  private var currentToColor = 10.0
  private var currentFieldNits = 4000.0
  /** of the view, 0 to 1 */
  private var evenness = 0.0
  private var hasColor = false
  private var isJumping = false

  /** cd/m² the eye is used to; 0 before the first [[follow]]. May be set, if the light is known; else [[jump]]. */
  var nits: Double = 0.0

  /** the light the eye is used to; the white of a screen before the first [[followColor]] */
  val color: LightColor = new LightColor

  /** what it takes for white: [[colorShare]] of the way from the white of a screen to [[color]] */
  val white: LightColor = new LightColor

  /** what a grey card is shown as by day, of white; a change is seen at once */
  def dayTone: Double = currentDayTone

  def dayTone_=(ofWhite: Double): Unit = {
    require(ofWhite > 0 && ofWhite <= 1, s"dayTone is above 0 and up to 1, not $ofWhite")
    currentDayTone = ofWhite
  }

  /** How much darker it is shown in less light, `dayTone × (nits / 3)^nightFall` under 3 cd/m²: 0 for as bright as by day, 1 for an eye that
   * does not get used to less than 3 cd/m². A change is seen at once. */
  def nightFall: Double = currentNightFall

  def nightFall_=(power: Double): Unit = {
    require(power >= 0 && power <= 1, s"nightFall is from 0 to 1, not $power")
    currentNightFall = power
  }

  /** How much brighter it is shown in more light than a field by day has, `dayTone × (nits / 4000)^dayRise` over 4000 cd/m², up to 0.6: 0 for as bright as a field,
   * so clouds and snow in the sun are grey as a grey card is; 0.6 shows them white. A change is seen at once. */
  def dayRise: Double = currentDayRise

  def dayRise_=(power: Double): Unit = {
    require(power >= 0 && power <= 1, s"dayRise is from 0 to 1, not $power")
    currentDayRise = power
  }

  /** What a field reads by the light there is now, cd/m², up to the 4000 of noon. An even view that is brighter, the inside of a cloud, is brighter to a [[dayRise]] than this and
   * not than a field at noon: nothing white is in it, for it is white itself. A view with dark and bright in it is as before. */
  def fieldNits: Double = currentFieldNits

  def fieldNits_=(nits: Double): Unit = {
    require(nits > 0 && nits <= EyeAdaptation.nitsOfField, s"fieldNits is above 0 and up to ${EyeAdaptation.nitsOfField}, not $nits")
    currentFieldNits = nits
  }

  /** seconds in which 63 % of the way is gone, in stops, while it is longer than [[slowWithin]] */
  def toLight: Double = currentToLight

  def toLight_=(seconds: Double): Unit = currentToLight = EyeAdaptation.checked("toLight", seconds)

  /** the same when it grows darker */
  def toDark: Double = currentToDark

  def toDark_=(seconds: Double): Unit = currentToDark = EyeAdaptation.checked("toDark", seconds)

  /** Stops. Nearer than this to the light it sees the eye is slower, by the square of what is left: lanterns that go by leave it nearly still, and what stays it is used to
   * in half a minute. 0 for an eye that is as quick to the end. A change is of the rest of the way. */
  def slowWithin: Double = currentSlowWithin

  def slowWithin_=(stops: Double): Unit = {
    require(stops >= 0 && stops < Double.PositiveInfinity, s"slowWithin is in stops, 0 or more, not $stops")
    currentSlowWithin = stops
  }

  /** cd/m²; it gets used to nothing darker. By default a third of a white wall under a sky without a moon. A street with lamps in a black night wants some 1: most of its
   * picture is black, and an eye used to that burns out all that is lit. What is above it changes nothing; raised over [[nits]] it is seen at once. */
  def leastNits: Double = currentLeastNits

  def leastNits_=(nits: Double): Unit = {
    require(nits > 0 && nits < Double.PositiveInfinity, s"leastNits is in cd/m2 above 0, not $nits")
    currentLeastNits = nits
  }

  /** How far a white card in coloured light comes to white: 0 for not at all, 1 for all the way. A change is seen at once. */
  def colorShare: Double = currentColorShare

  def colorShare_=(share: Double): Unit = {
    require(share >= 0 && share <= 1, s"colorShare is from 0 to 1, not $share")
    currentColorShare = share
    white.set(color.longs * share, color.shorts * share)
  }

  /** seconds in which 63 % of the way to another colour of light is gone */
  def toColor: Double = currentToColor

  def toColor_=(seconds: Double): Unit = currentToColor = EyeAdaptation.checked("toColor", seconds)

  /** To another place or hour at once: the next light and the next colour that are seen are taken at once. Till then it is used to what it was. */
  def jump(): Unit = {
    isJumping = true
    hasColor = false
  }

  /** @param seen    the `color` of a [[Meter]], or of a light that is known. The first is taken at once; null for none changes nothing
   * @param seconds since the last call
   * @return [[white]], for an [[EyeTone]] */
  def followColor(seen: LightColor | Null, seconds: Double): LightColor = {
    if (seen != null) {
      color.approach(seen, share = if (hasColor) 1 - Math.exp(-seconds / toColor) else 1)
      hasColor = true
    }
    white.set(color.longs * colorShare, color.shorts * colorShare)
    white
  }

  /** @param seen    cd/m²: of a [[Meter]], or known otherwise. The first is taken at once; what is no light, 0 or not a number, changes nothing
   * @param seconds since the last call
   * @param spread  of the [[Meter]], for [[fieldNits]]
   * @return [[exposure]] */
  def follow(seen: Double, seconds: Double, spread: Double = Double.PositiveInfinity): Double = {
    if (seen > 0 && seen < Double.PositiveInfinity) {
      val even = Math.clamp((EyeAdaptation.unevenFrom - spread) / (EyeAdaptation.unevenFrom - EyeAdaptation.evenTo), 0.0, 1.0)
      evenness = if (nits <= 0 || isJumping) even else even + (evenness - even) * Math.exp(-seconds / (if (even > evenness) toLight else toDark))
      val light = Math.max(seen, leastNits)
      if (nits <= 0 || isJumping) nits = light
      else {
        val stops = LightColor.log2(light / nits)
        nits = light * Math.pow(2, -Math.signum(stops) * left(Math.abs(stops), if (stops > 0) toLight else toDark, seconds))
      }
      isJumping = false
    }
    exposure
  }

  /** Of so many stops, some seconds later: the exact way of a speed that is 1 / `whole` a second beyond [[slowWithin]], and within it falls with the square of the stops
   * to 1 / `EyeAdaptation.slowest`. */
  private def left(stops: Double, whole: Double, seconds: Double): Double = {
    val near = Math.min(stops, slowWithin)
    val untilNear = if (near > 0) whole * Math.log(stops / near) else Double.PositiveInfinity
    if (seconds <= untilNear) stops * Math.exp(-seconds / whole)
    else {
      val least = 1 / Math.max(EyeAdaptation.slowest, whole)
      val share = near / slowWithin
      val gone = Math.exp(-least * (seconds - untilNear))
      near * gone / Math.sqrt(1 + share * share * (1 / whole - least) / least * (1 - gone * gone))
    }
  }

  /** per cd/m²: [[toneOf]] what the eye is used to is the exposure times that; of a sunny day before the first [[follow]] */
  def exposure: Double = {
    if (nits <= 0) Exposure.ofEv100(15)
    else {
      val known = Math.max(nits, leastNits)
      toneOf(known) / known
    }
  }

  /** what a grey card of so many cd/m² is shown as to an eye that is used to it, of white */
  def toneOf(nits: Double): Double = {
    val field = if (evenness == 0) EyeAdaptation.nitsOfField else EyeAdaptation.nitsOfField * Math.pow(fieldNits / EyeAdaptation.nitsOfField, evenness)
    val risen = dayTone * Math.pow(Math.max(nits / field, 1.0), dayRise)
    Math.min(risen, Math.max(dayTone, EyeAdaptation.brightest)) * Math.pow(Math.min(nits / EyeAdaptation.nitsOfDay, 1.0), nightFall)
  }
}


private object EyeAdaptation {
  /** under it rods take over, CIE 191 */
  private inline val nitsOfDay = 3.0

  /** a meadow or a road by a high sun, with some sky, reads less */
  private inline val nitsOfField = 4000.0

  /** stops from the darkest tenth to the brightest one: up to here a view is even, from there it is not */
  private inline val evenTo = 0.9
  private inline val unevenFrom = 1.6

  /** Of white: up to here `EyeTone` bends nothing by default. What shines over it goes up to the peak of a display for HDR as before. */
  private inline val brightest = 0.6

  /** seconds, as `toLight`, of an eye that is all but used to the light. With 20 it would be 0.3 stops off half a minute after a dive into the dark, with 6 lanterns move it more. */
  private inline val slowest = 10.0

  private def checked(name: String, seconds: Double): Double = {
    require(seconds > 0 && seconds < Double.PositiveInfinity, s"$name is in seconds above 0, not $seconds")
    seconds
  }
}

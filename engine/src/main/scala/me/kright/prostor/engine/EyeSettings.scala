package me.kright.prostor.engine

import me.kright.prostor.tone.{EyeGlare, EyeTone, Glare}

/** How an [[AppEye]] sees; without one nothing reads it. Any of it may change between two frames and costs nothing.
 *
 * @param glare      the strength of `Glare`: 1 is the eye, 0 is none
 * @param age        years, 0 to 120: an old eye scatters more, at 70 twice as much as at 25 from 5 degrees off a lamp on
 * @param pigmentation 0 for black, 0.5 brown, 1 blue and green, 1.2 light blue: a light one scatters more
 * @param toLight    seconds in which it goes 63 % of the way to more light
 * @param toDark     the same when it grows darker
 * @param slowWithin stops: nearer than this to the light it sees the eye is slower, so that it does not follow each lantern of a street; 0 for as quick to the end
 * @param leastNits  cd/m², it gets used to nothing darker; some 1 for lamps in a black night, which are white else; a night without lamps is black by it
 * @param dayRise    how much brighter than a field clouds and snow in the sun are shown, over 4000 cd/m²: 0 for not at all, all are a middle grey then; 0.6 for a flight among clouds
 * @param brightBias how far what is bright outweighs what is dark, 0 to 1: at 1 a sunny road is not burnt out from a dark cabin, but by night a few lamps darken the street
 * @param highlightsFrom of the peak of the screen, 0.2 to 0.9: brighter light is bent to fit under the peak; at 0.3 clouds and snow in the sun are less white; what is under it stays
 * @param colorShare how far it gets used to the colour of light: 0 for not at all, 1 for a white card that is white in any light
 * @param toColor    seconds in which it goes 63 % of the way to another colour */
final case class EyeSettings(glare: Double = 1,
                             age: Double = 25,
                             pigmentation: Double = 0.5,
                             toLight: Double = 0.7,
                             toDark: Double = 4,
                             slowWithin: Double = 2,
                             leastNits: Double = 1e-5,
                             dayRise: Double = 0,
                             brightBias: Double = 0,
                             highlightsFrom: Double = 0.6,
                             colorShare: Double = 0,
                             toColor: Double = 10) derives CanEqual {
  EyeSettings.requireWithin("glare", glare, 0, Glare.strongest)
  EyeSettings.requireWithin("age", age, 0, EyeGlare.oldest)
  EyeSettings.requireWithin("pigmentation", pigmentation, 0, EyeGlare.lightest)
  EyeSettings.requireAboveZero("toLight", toLight)
  EyeSettings.requireAboveZero("toDark", toDark)
  require(slowWithin >= 0 && slowWithin < Double.PositiveInfinity, s"eye: slowWithin $slowWithin")
  EyeSettings.requireAboveZero("leastNits", leastNits)
  EyeSettings.requireWithin("dayRise", dayRise, 0, 1)
  EyeSettings.requireWithin("brightBias", brightBias, 0, 1)
  EyeSettings.requireWithin("highlightsFrom", highlightsFrom, EyeTone.softest, EyeTone.hardest)
  EyeSettings.requireWithin("colorShare", colorShare, 0, 1)
  EyeSettings.requireAboveZero("toColor", toColor)
}


object EyeSettings {
  private def requireWithin(name: String, value: Double, least: Double, most: Double): Unit =
    require(value >= least && value <= most, s"eye: $name $value, and it is from $least to $most")

  private def requireAboveZero(name: String, value: Double): Unit = require(value > 0 && value < Double.PositiveInfinity, s"eye: $name $value")
}

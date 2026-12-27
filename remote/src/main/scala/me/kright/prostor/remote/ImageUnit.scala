package me.kright.prostor.remote

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.prostor.inspector.{ImageNumbers, NumberSpread}
import me.kright.prostor.view.Camera
import me.kright.prostor.vulkan.VulkanFormat

/** what the numbers of an image mean */
private[remote] enum ImageUnit derives CanEqual {
  /** as they are */
  case Stored
  /** @param scale what cd/m² are multiplied by in it */
  case Light(scale: Double)
  /** the depth of what this camera sees */
  case Metres(camera: Camera)

  def name: String = this match {
    case Stored => ""
    case Light(_) => " cd/m2"
    case Metres(_) => " m, by the logarithm; black is also where nothing was drawn"
  }

  def textOf(numbers: ImageNumbers, channel: Int): String = {
    val spread = numbers.spread(channel)
    if (spread.count == 0) "no number that is one" else textOf(spread, numbers)
  }

  private def textOf(spread: NumberSpread, numbers: ImageNumbers): String = this match {
    case Stored => s"from ${NodeText.number(spread.least)} to ${NodeText.number(spread.most)}, the mean ${NodeText.number(spread.mean)}"
    case Light(scale) => s"from ${NodeText.number(spread.least / scale)} to ${NodeText.number(spread.most / scale)} cd/m2, the mean ${NodeText.number(spread.mean / scale)}"
    case Metres(camera) =>
      if (spread.most <= 0) "nothing was drawn"
      else s"from ${NodeText.number(ImageUnit.metresOf(spread.most, camera))} m to ${NodeText.number(ImageUnit.metresOf(ImageUnit.leastDrawn(numbers), camera))} m${if (spread.least > 0) "" else ", and in a part nothing was drawn"}"
  }

  /** light is white from four times its mean on, for one sun would make all the rest black */
  def rangeOf(numbers: ImageNumbers, format: VulkanFormat, black: Option[Double], white: Option[Double]): NumberRange = {
    val spreads = (0 until Math.min(numbers.channels, 3)).map(numbers.spread).filter(_.count > 0)
    val (from, to) = if (spreads.isEmpty) (0.0, 1.0) else this match {
      case Stored if !format.toString.endsWith("Float") => (0.0, 1.0)
      case Stored => (Math.min(spreads.map(_.least).min, 0.0), Math.min(spreads.map(_.most).max, 4 * spreads.map(_.mean.abs).max))
      case Light(scale) => (0.0, Math.min(spreads.map(_.most).max, 4 * spreads.map(_.mean).max) / scale)
      case Metres(camera) =>
        // the farthest is still told from nothing
        if (spreads(0).most > 0) (1.3 * ImageUnit.shownMetres(ImageUnit.leastDrawn(numbers), camera), ImageUnit.shownMetres(spreads(0).most, camera)) else (2 * camera.near, camera.near)
    }
    val (first, last) = (black.getOrElse(from), white.getOrElse(to))
    NumberRange(first, if (last == first) first + 1 else last)
  }

  /** from what is stored to what a display is sent */
  def shownBy(range: NumberRange, format: VulkanFormat): Double => Double = this match {
    case Stored =>
      val isLight = format.srgb || format.toString.endsWith("Float")
      value => { val share = range.shareOf(value); if (isLight) SrgbCurve.fromLinear(share) else share }
    case Light(scale) => value => SrgbCurve.fromLinear(range.shareOf(value / scale))
    case Metres(camera) => value => if (value <= 0) 0 else Math.log(ImageUnit.shownMetres(value, camera) / range.black) / Math.log(range.white / range.black)
  }
}


private[remote] object ImageUnit {
  /** metres: without perspective what is behind the eye is seen too, and has no logarithm */
  private inline val nearestShown = 1e-4

  /** along the axis of the view, from the eye */
  private def metresOf(depth: Double, camera: Camera): Double = camera.near / (depth + camera.depthOfFar) - camera.begins

  private def shownMetres(depth: Double, camera: Camera): Double = Math.max(metresOf(depth, camera), nearestShown)

  private def leastDrawn(numbers: ImageNumbers): Double = {
    var least = Float.PositiveInfinity
    var at = 0
    while (at < numbers.stored.length) {
      if (numbers.stored(at) > 0) least = Math.min(least, numbers.stored(at))
      at += 4
    }
    least
  }
}

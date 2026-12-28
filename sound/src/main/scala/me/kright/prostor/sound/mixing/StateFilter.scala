package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.SoundBlock

/** A filter of second order whose numbers may change while it sounds: a state-variable one after Andrew Simper, with trapezoids for its integrals. */
private[sound] final class StateFilter {
  private var first, second = 0.0
  private var a1 = 1.0
  private var a2, a3 = 0.0
  private var ofInput = 1.0
  private var ofBand, ofLow = 0.0

  /** no ripple before the slope of 12 dB an octave
   *
   * @param warped of [[StateFilter.warped]] for the frequency where 3 dB are gone */
  def lowPass(warped: Double): Unit = set(warped, StateFilter.flat, ofInput = 0, ofBand = 0, ofLow = 1)

  /** what is at the frequency goes through as it is, 6 dB an octave are taken on both sides */
  def bandPass(warped: Double, octaves: Double): Unit = {
    val damping = 2 * Math.sinh(Math.log(2) / 2 * octaves)
    set(warped, damping, ofInput = 0, ofBand = damping, ofLow = 0)
  }

  /** of white noise what [[bandPass]] lets through, by the mean square */
  def shareOfNoise: Double = a2 * ofBand

  /** @param q how narrow: 1.4 for an octave */
  def bell(warped: Double, q: Double, db: Double): Unit = {
    val strength = Math.pow(10, db / 40)
    val damping = 1 / (q * strength)
    set(warped, damping, ofInput = 1, ofBand = damping * (strength * strength - 1), ofLow = 0)
  }

  /** what is below by `db` */
  def lowShelf(warped: Double, db: Double): Unit = {
    val strength = Math.pow(10, db / 40)
    set(warped / Math.sqrt(strength), StateFilter.flat, ofInput = 1, ofBand = StateFilter.flat * (strength - 1), ofLow = strength * strength - 1)
  }

  /** what is above by `db` */
  def highShelf(warped: Double, db: Double): Unit = {
    val strength = Math.pow(10, db / 40)
    val square = strength * strength
    set(warped * Math.sqrt(strength), StateFilter.flat, ofInput = square, ofBand = StateFilter.flat * (1 - strength) * strength, ofLow = 1 - square)
  }

  private def set(warped: Double, damping: Double, ofInput: Double, ofBand: Double, ofLow: Double): Unit = {
    a1 = 1 / (1 + warped * (warped + damping))
    a2 = warped * a1
    a3 = warped * a2
    this.ofInput = ofInput
    this.ofBand = ofBand
    this.ofLow = ofLow
    forgetTraces()
  }

  def reset(): Unit = {
    first = 0
    second = 0
  }

  /** [[process]] for one sample */
  def next(in: Double): Double = {
    val rest = in - second
    val band = a1 * first + a2 * rest
    val low = second + a2 * first + a3 * rest
    first = Samples.orSilence(2 * band - first)
    second = Samples.orSilence(2 * low - second)
    ofInput * in + ofBand * band + ofLow * low
  }

  def process(samples: Array[Float]): Unit = {
    var one = first
    var two = second
    var i = 0
    while (i < samples.length) {
      val in = samples(i).toDouble
      val rest = in - two
      val band = a1 * one + a2 * rest
      val low = two + a2 * one + a3 * rest
      one = 2 * band - one
      two = 2 * low - two
      samples(i) = (ofInput * in + ofBand * band + ofLow * low).toFloat
      i += 1
    }
    first = one
    second = two
    forgetTraces()
  }

  private def forgetTraces(): Unit = {
    first = Samples.orSilence(first)
    second = Samples.orSilence(second)
  }
}


private[sound] object StateFilter {
  private val flat = Math.sqrt(2)

  def warped(hertz: Double): Double = Math.tan(Math.PI * Math.min(hertz, 20_000) / SoundBlock.rate)
}

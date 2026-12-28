package me.kright.prostor.sound.files

/** What stands between samples. */
private[sound] object Sinc {
  /** under a window of Kaiser
   *
   * @param at     samples from the middle
   * @param half   samples to where it ends
   * @param cutoff a share of half the rate
   * @param beta   more is less of false tones, and a slope that begins earlier */
  def windowed(at: Double, half: Double, cutoff: Double, beta: Double): Double = {
    val share = at / half
    if (Math.abs(share) >= 1) return 0

    val phase = Math.PI * at * cutoff
    val sinc = if (Math.abs(phase) < 1e-9) 1.0 else Math.sin(phase) / phase
    cutoff * sinc * bessel(beta * Math.sqrt(1 - share * share)) / bessel(beta)
  }

  /** of the first kind, order 0, with an imaginary argument */
  private def bessel(x: Double): Double = {
    var sum = 1.0
    var term = 1.0
    var k = 1
    while (term > 1e-12 * sum) {
      term *= (x / 2 / k) * (x / 2 / k)
      sum += term
      k += 1
    }
    sum
  }
}

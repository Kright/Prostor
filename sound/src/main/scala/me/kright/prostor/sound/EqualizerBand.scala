package me.kright.prostor.sound

/** @param db at `hertz`, half of it at the edges */
final case class EqualizerBand(hertz: Double, db: Double, octaves: Double = 1) derives CanEqual {
  require(hertz > 0 && hertz <= 20_000 && octaves > 0, s"a band of 0 to 20 000 Hz and over 0 octaves, not $hertz Hz and $octaves")
}

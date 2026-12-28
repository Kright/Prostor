package me.kright.prostor.voices

/** A tone at which a pipe, a box or a tyre rings, whatever goes through it.
 *
 * @param octaves how wide: 0.3 is a clear tone, 1 a colour
 * @param share   how strong beside the others */
final case class RingSound(hertz: Double, octaves: Double, share: Double = 1) derives CanEqual, SoundNumbers {
  require(hertz >= 10 && hertz <= 16_000 && octaves >= 0.05 && octaves <= 6 && Math.abs(share) <= 1000, s"a ring of 10 to 16 000 Hz, 0.05 to 6 octaves and a share, not $this")
}

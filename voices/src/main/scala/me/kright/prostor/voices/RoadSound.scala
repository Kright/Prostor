package me.kright.prostor.voices

import scala.collection.immutable.ArraySeq

/** What a ground does to the sound of a tyre: a game adds its own to those that are named here.
 *
 * @param squeal     how much of a squeal it lets there be: 1 of asphalt, 0 where nothing sticks
 * @param hum        of the tread, 1 on asphalt
 * @param rub        of rubber that slides, 1 on asphalt
 * @param knocks     of stones, seams or ribs that lie `stone` metres apart
 * @param unevenness of the stones, a share: ribs that lie evenly have a tone, stones of a street rattle
 * @param swish      of grass, water or sand that is pushed aside, around `swishHertz`
 * @param bumps      of a ground that is uneven without an order: they go into what rings in the tyre */
final case class RoadSound(squeal: Double = 1, hum: Double = 1, rub: Double = 1, knocks: Double = 0, stone: Double = 0.11, unevenness: Double = 0.8,
                           swish: Double = 0, swishHertz: Double = 330, bumps: Double = 0) derives CanEqual, SoundNumbers {
  require(ArraySeq(squeal, hum, rub, knocks, swish, bumps).forall(share => share >= 0 && share <= 100), s"shares of 0 to 100, not $this")
  require(unevenness >= 0 && unevenness <= 1, s"an unevenness of 0 to 1, not $unevenness")
  require(stone >= 0.01 && stone <= 100 && swishHertz >= 10 && swishHertz <= 16_000, s"stones of 0.01 to 100 m and a swish of 10 to 16 000 Hz, not $stone and $swishHertz")
}


object RoadSound {
  val asphalt: RoadSound = RoadSound()
  /** stones of a street, 11 cm */
  val setts: RoadSound = RoadSound(squeal = 0.5, knocks = 1)
  val grass: RoadSound = RoadSound(squeal = 0, hum = 0.3, swish = 1.5)
  val gravel: RoadSound = RoadSound(squeal = 0, hum = 0.5, rub = 1.5, knocks = 0.7, stone = 0.03, swish = 2, swishHertz = 1200, bumps = 1)
  /** the ribs at the edge of a race track */
  val kerb: RoadSound = RoadSound(squeal = 0.6, knocks = 1.5, stone = 0.35, unevenness = 0.1)
}

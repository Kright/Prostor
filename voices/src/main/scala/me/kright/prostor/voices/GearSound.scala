package me.kright.prostor.voices

import scala.collection.immutable.ArraySeq

/** How the teeth of a gearbox and of the axle whine under a load.
 *
 * @param levelDb   a metre away, of a pair of the gearbox under all of the load, with the drive shaft at `fullRpm`; half the load or half the revolutions take 6 dB
 * @param gears     from the first one
 * @param axle      the pair between the drive shaft and the wheels: heard in each gear
 * @param coast     how strongly teeth whine when the car drives its engine, a share: then they lie on their other sides
 * @param overtones strong ones, 0.5, are of straight teeth
 * @param wavers    how much a tone swells and falls with each turn of the shaft, a share: no wheel is quite round */
final case class GearSound(levelDb: Double = 72, fullRpm: Double = 4000, gears: ArraySeq[GearPair] = GearSound.six, reverse: GearPair = GearPair(11, 38, moreDb = 12),
                           axle: GearPair = GearPair(10, 39, moreDb = -3), coast: Double = 0.6, overtones: Double = 0.2, wavers: Double = 0.15) derives CanEqual, SoundNumbers {
  require(levelDb <= 160 && fullRpm >= 1 && fullRpm <= GearSound.mostRpm && gears.nonEmpty, s"up to 160 dB, at 1 to ${GearSound.mostRpm} in a minute, and a gear at least, not $levelDb, $fullRpm, $gears")
  require(coast >= 0 && coast <= 10 && overtones >= 0 && overtones <= 2 && wavers >= 0 && wavers <= 1, s"a coast of 0 to 10, overtones of 0 to 2, wavers of 0 to 1, not $coast, $overtones, $wavers")

  /** the most it reaches a metre away, for its source */
  def mostDb: Double = levelDb + 3 + Math.max(0, Math.max(axle.moreDb, Math.max(reverse.moreDb, gears.map(_.moreDb).max)))
}


object GearSound {
  private[voices] inline val mostRpm = 20_000.0
  /** 3.7, 2.2, 1.5, 1.2, 0.94 and 0.74 turns of the engine for one of the drive shaft */
  private val six = ArraySeq(GearPair(11, 41), GearPair(19, 42), GearPair(23, 35), GearPair(28, 33), GearPair(32, 30), GearPair(35, 26))

  /** of a road car: teeth on a slant, a whine that is hardly there */
  val road: GearSound = GearSound()
  /** of a race car: straight teeth, which shout over the engine */
  val straight: GearSound = GearSound(levelDb = 92, reverse = GearPair(11, 38), coast = 0.8, overtones = 0.5, wavers = 0.3)
}

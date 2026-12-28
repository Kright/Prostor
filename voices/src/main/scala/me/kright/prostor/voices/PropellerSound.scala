package me.kright.prostor.voices

import scala.collection.immutable.ArraySeq

/** How a propeller or a rotor sounds. A blade that goes by presses the air aside, and the nearer its tip is to the speed of sound the sharper.
 *
 * @param levelDb a metre away, from its side, under full load, with tips at 0.85 of the speed of sound; the slap goes by the fifth power of their speed
 * @param blades  how strong each is: hardly alike
 * @param radius  metres from the shaft to a tip
 * @param noise   of the air at the blades
 * @param wander  of its revolutions about what they are told to be, a share */
final case class PropellerSound(levelDb: Double = 113.3, blades: ArraySeq[Double] = ArraySeq(1.0, 0.94), radius: Double = 1.4, noise: Double = 1, wander: Double = 0.003) derives CanEqual, SoundNumbers {
  require(levelDb <= 160 && radius >= 0.01 && radius <= 20 && noise >= 0 && noise <= 100 && wander >= 0 && wander <= 0.05, s"up to 160 dB, a radius of 0.01 to 20 m, a noise of 0 to 100, a wander up to 0.05, not $levelDb, $radius, $noise, $wander")
  require(blades.nonEmpty && blades.size <= 16 && blades.forall(blade => blade >= 0 && blade <= 10), s"1 to 16 blades, each of a strength of 0 to 10, not $blades")

  /** the most it reaches a metre away, for its source */
  def mostDb: Double = levelDb + 5

  private[voices] lazy val gain: Double =
    VoiceLevels.gains(new PropellerMachine(this, seed = 0, gain = 1), Array(0.85 * PropellerSound.speedOfSound / (2 * Math.PI * radius), 1, 1), ArraySeq(levelDb)).head
}


object PropellerSound {
  private[voices] inline val speedOfSound = 343.0
}

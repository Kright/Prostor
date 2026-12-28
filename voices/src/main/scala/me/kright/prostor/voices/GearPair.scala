package me.kright.prostor.voices

/** Two wheels that mesh. Their tone is of the teeth that meet in a second.
 *
 * @param driving teeth of the wheel on the side of the engine
 * @param driven  teeth of the one on the side of the wheels of the car
 * @param moreDb  louder than the others of its gearbox, as one with straight teeth is */
final case class GearPair(driving: Double, driven: Double, moreDb: Double = 0) derives CanEqual, SoundNumbers {
  require(driving >= 1 && driving <= 1000 && driven >= 1 && driven <= 1000 && moreDb >= -100 && moreDb <= 60, s"1 to 1000 teeth on each wheel, and -100 to 60 dB more, not $this")

  /** turns of the driving wheel for one of the other */
  def ratio: Double = driven / driving
}

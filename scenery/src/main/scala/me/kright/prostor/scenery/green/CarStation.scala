package me.kright.prostor.scenery.green

/** The body of a car across, at one place along it. A station whose roof is its shoulder has no cabin.
 *
 * @param z        ahead, metres
 * @param half     of its width at the shoulder
 * @param halfRoof of its width over the windows */
final case class CarStation(z: Double, bottom: Double, shoulder: Double, roof: Double, half: Double, halfRoof: Double) derives CanEqual {
  def hasCabin: Boolean = roof > shoulder + 0.02
}

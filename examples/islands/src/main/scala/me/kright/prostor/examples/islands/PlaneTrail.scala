package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.smoke.{Smoke, SmokeColor, SmokeHue, SmokeKind, SmokeSettings}

/** White smoke that the plane draws in the air: it widens, goes with the wind and is gone within a minute.
 *
 * @param isWeak for a card that shares its memory with the processor */
final class PlaneTrail(smoke: Smoke, ground: Archipelago, isWeak: Boolean) {
  private val thin = smoke.source(PlaneTrail.thin)
  private val dense = smoke.source(PlaneTrail.dense)
  smoke.settings = (if (isWeak) SmokeSettings.light else SmokeSettings()).copy(farthest = 1500, hue = SmokeHue.grey)
  smoke.wind = IslandsGame.clouds.wind
  smoke.ground = (x, z) => ground.surface(x, z)

  /** false: no more is made, and what there is goes its way */
  var isOn = true
  /** m² of extinction for each metre of the way, of what is made from now on */
  var thickness: Double = PlaneTrail.faint

  /** once a frame
   *
   * @param pose  of the plane at the end of `seconds`
   * @param speed m/s */
  def show(pose: Pga3dMotor, speed: Double, seconds: Double): Unit = {
    val place = pose.sandwich(PlaneTrail.nozzle).toPoint
    val amount = if (isOn) thickness * speed else 0
    val isDense = thickness > PlaneTrail.mostOfThin
    thin.emit(place, Pga3dVector.zero, if (isDense) 0 else amount)
    dense.emit(place, Pga3dVector.zero, if (isDense) amount else 0)
    smoke.advance(seconds)
  }

  /** the plane is somewhere else at once */
  def forget(): Unit = smoke.reset()
}


object PlaneTrail {
  // drops of oil take no light. The eye goes with the plane, and billows of thin smoke that rush by it flicker: so it has almost none
  private val thin = SmokeKind(radius = 0.4, rise = 0, spread = 0.3, life = 20, billows = 0.15, fineness = 0.25, color = SmokeColor(1, 1, 1), turbulence = 0.2)
  private val dense = thin.copy(spread = 0.05, life = 40, billows = 0.6)
  /** the thickest that is `thin`: from the side a quarter of the light goes through it at the plane */
  private inline val mostOfThin = 0.5
  /** behind the tail */
  private val nozzle = Pga3dPoint(0, 0.25, -4.2)

  /** like exhaust: the land is seen through it, along it too */
  inline val faint = 0.12
  /** white, and nothing is seen through it near the plane */
  inline val ofAirShow = 3.0
}

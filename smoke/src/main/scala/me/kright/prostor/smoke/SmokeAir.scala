package me.kright.prostor.smoke

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dVector

import scala.collection.mutable.ArrayBuffer

/** The air smoke moves in: the wind, the turbulence it carries along, what bodies push aside and drag. */
private[smoke] final class SmokeAir {
  /** m/s, 5 m over the ground and higher */
  var wind: Pga3dVector = Pga3dVector(0.9, 0, 0.35)
  var ground: SmokeGround = SmokeGround.level(0)
  val bodies: ArrayBuffer[SmokeBody] = ArrayBuffer[SmokeBody]()

  private val waves = new AirWaves
  /** how far the wind has carried the waves, m */
  private var carriedX, carriedY, carriedZ = 0.0
  private var seconds = 0.0

  /** @param time    s since the start
   * @param passed  s since the last call
   * @param share   of the way the bodies go in this `advance` */
  def goTo(time: Double, passed: Double, share: Double): Unit = {
    seconds = time
    carriedX += 0.6 * wind.x * passed
    carriedY += 0.6 * wind.y * passed
    carriedZ += 0.6 * wind.z * passed
    for (i <- FastRange(bodies.length)) bodies(i).goTo(share, time)
  }

  /** @param height over the ground
   * @param stir   how many times stronger the turbulence is: young smoke is stirred more */
  def fill(flow: AirFlow, x: Double, y: Double, z: Double, height: Double, stir: Double): Unit = {
    flow.clear()
    val share = Math.min(0.35 + 0.25 * Math.max(height, 0), 1)
    flow.add(wind.x * share, wind.y * share, wind.z * share)
    waves.addTo(flow, x - carriedX, y - carriedY, z - carriedZ, seconds, stir)
    for (i <- FastRange(bodies.length)) bodies(i).addTo(flow, x, y, z)
  }

  /** out of the bodies, where they are `later`, and over the ground */
  def keepOut(place: MutableVector, later: Double, radius: Double): Unit = {
    val lowest = ground.heightAt(place.x, place.z) + SmokeAir.lying * radius
    for (i <- FastRange(bodies.length)) bodies(i).keepOut(place, later, lowest)
    place.y = Math.max(place.y, lowest)
  }

  def reset(): Unit = {
    carriedX = 0
    carriedY = 0
    carriedZ = 0
    for (i <- FastRange(bodies.length)) bodies(i).reset()
  }
}


private object SmokeAir {
  /** the height of the middle of a puff that lies on the ground, in its radii: it is wide and flat there */
  private val lying = 0.22
}

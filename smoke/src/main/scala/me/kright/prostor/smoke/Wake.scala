package me.kright.prostor.smoke

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dVector

/** The air a body has dragged along and left behind: pieces that slow down, widen and turn as two rolls, down in the middle and up outside. */
private[smoke] final class Wake {
  private val capacity = Math.ceil(Wake.life / Wake.pause).toInt + 1
  private val bornX, bornY, bornZ, velocityX, velocityZ, sideX, sideZ, bornRadius, bornAt = new Array[Double](capacity)
  /** of now */
  private val x, y, z, radius, strength = new Array[Double](capacity)
  private var first = 0
  private var size = 0
  private var lastAt = Double.NegativeInfinity
  /** a ball around all of them */
  private var middleX, middleY, middleZ, reach = 0.0

  /** The place is behind the body, at half its height.
   *
   * @param velocity of the body */
  def follow(atX: Double, atY: Double, atZ: Double, velocity: Pga3dVector, width: Double, seconds: Double): Unit = {
    while (size > 0 && seconds - bornAt(first) > Wake.life) {
      first = (first + 1) % capacity
      size -= 1
    }
    val speed = Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z)
    if (seconds - lastAt > Wake.pause - 1e-6 && speed > 1) {
      val i = (first + size) % capacity
      bornX(i) = atX
      bornY(i) = atY
      bornZ(i) = atZ
      velocityX(i) = velocity.x * 0.42
      velocityZ(i) = velocity.z * 0.42
      sideX(i) = velocity.z / speed
      sideZ(i) = -velocity.x / speed
      bornRadius(i) = width * 0.6
      bornAt(i) = seconds
      size += 1
      lastAt = seconds
    }
    showAt(seconds)
  }

  def clear(): Unit = {
    size = 0
    reach = 0
    lastAt = Double.NegativeInfinity
  }

  def addTo(flow: AirFlow, atX: Double, atY: Double, atZ: Double): Unit = {
    if (size == 0 || squareOf(atX - middleX, atY - middleY, atZ - middleZ) > reach * reach) return

    for (k <- FastRange(size)) {
      val i = (first + k) % capacity
      val dx = atX - x(i)
      val dy = atY - y(i)
      val dz = atZ - z(i)
      val away = squareOf(dx, dy, dz) / (radius(i) * radius(i))
      if (away < Wake.edge) {
        val share = Math.exp(-away) * strength(i)
        val aside = dx * sideX(i) + dz * sideZ(i)
        val roll = 1.6 * share
        // no step in the middle: two puffs side by side would part there
        val outwards = -Math.clamp(3 * aside / radius(i), -1.0, 1.0) * roll * (dy / radius(i) - 0.1)
        flow.add(0.5 * share * velocityX(i) + sideX(i) * outwards,
          0.25 * share + roll * (Math.abs(aside) / radius(i) - 0.35),
          0.5 * share * velocityZ(i) + sideZ(i) * outwards)
      }
    }
  }

  private def showAt(seconds: Double): Unit = {
    var lowX, lowY, lowZ = Double.PositiveInfinity
    var highX, highY, highZ = Double.NegativeInfinity
    for (k <- FastRange(size)) {
      val i = (first + k) % capacity
      val age = seconds - bornAt(i)
      val gone = 0.42 * (1 - Math.exp(-age / 0.7))
      x(i) = bornX(i) + velocityX(i) * gone
      y(i) = bornY(i) + 0.1 * age
      z(i) = bornZ(i) + velocityZ(i) * gone
      radius(i) = bornRadius(i) + 0.7 * age
      strength(i) = Math.exp(-age / 0.8)
      lowX = Math.min(lowX, x(i))
      lowY = Math.min(lowY, y(i))
      lowZ = Math.min(lowZ, z(i))
      highX = Math.max(highX, x(i))
      highY = Math.max(highY, y(i))
      highZ = Math.max(highZ, z(i))
      reach = Math.max(if (k == 0) 0 else reach, radius(i))
    }
    middleX = (lowX + highX) / 2
    middleY = (lowY + highY) / 2
    middleZ = (lowZ + highZ) / 2
    reach = reach * Math.sqrt(Wake.edge) + Math.sqrt(squareOf(highX - lowX, highY - lowY, highZ - lowZ)) / 2
  }

  private def squareOf(dx: Double, dy: Double, dz: Double): Double = dx * dx + dy * dy + dz * dz
}


private object Wake {
  /** s: what is left of a piece then is not felt */
  private val life = 2.6
  /** s between two pieces */
  private val pause = 1.0 / 15
  /** radii, squared: farther from its middle a piece is not felt */
  private val edge = 6.0
}

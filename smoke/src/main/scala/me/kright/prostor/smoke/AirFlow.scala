package me.kright.prostor.smoke

/** The air at one place: a sum that is filled anew for each puff, for an object a puff would be too many. */
private[smoke] final class AirFlow {
  /** m/s */
  var x, y, z = 0.0
  /** the curl of it, 1/s: twice the speed it turns with */
  var curlX, curlY, curlZ = 0.0

  def clear(): Unit = {
    x = 0
    y = 0
    z = 0
    curlX = 0
    curlY = 0
    curlZ = 0
  }

  def add(vx: Double, vy: Double, vz: Double): Unit = {
    x += vx
    y += vy
    z += vz
  }
}

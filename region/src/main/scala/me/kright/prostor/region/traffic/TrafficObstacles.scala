package me.kright.prostor.region.traffic

/** What stands or goes in the way of the cars of a [[Traffic]] and is not one of them, as round things on the map: told anew for each step. */
final class TrafficObstacles {
  var count = 0
  var x, y, z, velocityX, velocityZ, radius: Array[Double] = new Array(16)

  def clear(): Unit = count = 0

  def add(atX: Double, atY: Double, atZ: Double, velocityX: Double, velocityZ: Double, radius: Double): Unit = {
    if (count == x.length) grow()
    x(count) = atX
    y(count) = atY
    z(count) = atZ
    this.velocityX(count) = velocityX
    this.velocityZ(count) = velocityZ
    this.radius(count) = radius
    count += 1
  }

  /** Something long, by its middle, as round ones in a row.
   *
   * @param wayX level, of the length 1, along it */
  def addLong(atX: Double, atY: Double, atZ: Double, wayX: Double, wayZ: Double, length: Double, width: Double, velocityX: Double, velocityZ: Double): Unit = {
    if (width > length) {
      addLong(atX, atY, atZ, -wayZ, wayX, width, length, velocityX, velocityZ)
      return
    }
    val radius = width / 2
    val half = Math.max(length / 2 - radius, 0)
    val steps = Math.ceil(2 * half / radius - 1e-9).toInt
    var i = 0
    while (i <= steps) {
      val along = if (steps == 0) 0.0 else half * (2.0 * i / steps - 1)
      add(atX + wayX * along, atY, atZ + wayZ * along, velocityX, velocityZ, radius)
      i += 1
    }
  }

  def addAll(others: TrafficObstacles): Unit = {
    var i = 0
    while (i < others.count) {
      add(others.x(i), others.y(i), others.z(i), others.velocityX(i), others.velocityZ(i), others.radius(i))
      i += 1
    }
  }

  private def grow(): Unit = {
    val size = 2 * count
    x = java.util.Arrays.copyOf(x, size).nn
    y = java.util.Arrays.copyOf(y, size).nn
    z = java.util.Arrays.copyOf(z, size).nn
    velocityX = java.util.Arrays.copyOf(velocityX, size).nn
    velocityZ = java.util.Arrays.copyOf(velocityZ, size).nn
    radius = java.util.Arrays.copyOf(radius, size).nn
  }
}

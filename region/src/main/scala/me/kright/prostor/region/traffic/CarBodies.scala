package me.kright.prostor.region.traffic

/** Where cars are, on squares of the ground: tells who stands or drives in the way of a car, whichever lane it is on. Without garbage. */
final class CarBodies(traffic: Traffic) {
  import CarBodies.*

  private val first = Array.fill(squares * squares)(-1)
  private val after = new Array[Int](traffic.count)
  /** the way ahead of who asks, as points and metres from its axle in front */
  private val pathX, pathZ, pathAlong = new Array[Double](longest)
  private var points = 0

  /** m/s at which who is in the way goes on along it */
  var speed = 0.0

  /** takes all where they are now */
  def place(): Unit = {
    java.util.Arrays.fill(first, -1)
    var car = 0
    while (car < traffic.count) {
      if (traffic.way(car) >= 0) {
        val square = squareOf(traffic.x(car), 0, traffic.z(car), 0)
        after(car) = first(square)
        first(square) = car
      }
      car += 1
    }
  }

  def clear(): Unit = points = 0

  def isFull: Boolean = points == longest

  def add(x: Double, z: Double, along: Double): Unit = {
    pathX(points) = x
    pathZ(points) = z
    pathAlong(points) = along
    points += 1
  }

  /** Metres that are free before the bumper on the way that has been added, infinite if all of it is; [[speed]] is that of who ends it. Of two that are in each other's way the one that is less far waits. */
  def free(car: Int): Double = {
    var least = Double.PositiveInfinity
    if (points > 0) {
      val middle = points / 2
      var dx = -1
      while (dx <= 1) {
        var dz = -1
        while (dz <= 1) {
          var other = first(squareOf(pathX(middle), dx, pathZ(middle), dz))
          while (other >= 0) {
            if (other != car && traffic.way(other) != traffic.way(car)) least = Math.min(least, before(car, other, least))
            other = after(other)
          }
          dz += 1
        }
        dx += 1
      }
    }
    least
  }

  /** whether somebody is so near to a place */
  def isTaken(x: Double, z: Double, metres: Double): Boolean = {
    var isFound = false
    var dx = -1
    while (dx <= 1) {
      var dz = -1
      while (dz <= 1) {
        var other = first(squareOf(x, dx, z, dz))
        while (other >= 0) {
          if (traffic.way(other) >= 0 && Math.hypot(traffic.x(other) - x, traffic.z(other) - z) < metres + traffic.length(other) / 2) isFound = true
          other = after(other)
        }
        dz += 1
      }
      dx += 1
    }
    isFound
  }

  private def before(car: Int, other: Int, least: Double): Double = {
    val (ownX, ownZ) = (traffic.wayX(car), traffic.wayZ(car))
    val (wayX, wayZ) = (traffic.wayX(other), traffic.wayZ(other))
    val cosine = ownX * wayX + ownZ * wayZ
    // the bumpers
    val (ownFrontX, ownFrontZ) = (traffic.x(car) + ownX * traffic.front(car), traffic.z(car) + ownZ * traffic.front(car))
    val (frontX, frontZ) = (traffic.x(other) + wayX * traffic.front(other), traffic.z(other) + wayZ * traffic.front(other))
    val ahead = (frontX - ownFrontX) * ownX + (frontZ - ownFrontZ) * ownZ
    val behind = (ownFrontX - frontX) * wayX + (ownFrontZ - frontZ) * wayZ
    // who comes against it has a lane of its own, and at a crossing another turn
    if (cosine < -0.7 || Math.abs(traffic.y(other) - traffic.y(car)) > 2.5 || ahead < behind || ahead == behind && car < other) return Double.PositiveInfinity
    // between the middles of its ends, as if these were round
    val half = traffic.halfWidth(other)
    val long = traffic.length(other) - 2 * half
    val (fromX, fromZ) = (frontX - wayX * half, frontZ - wayZ * half)
    val room = half + traffic.halfWidth(car) + 0.15
    var i = 0
    while (i < points && pathAlong(i) - traffic.front(car) < least) {
      val (toX, toZ) = (pathX(i) - fromX, pathZ(i) - fromZ)
      val back = Math.clamp(-(toX * wayX + toZ * wayZ), 0.0, long)
      val (asideX, asideZ) = (toX + wayX * back, toZ + wayZ * back)
      if (asideX * asideX + asideZ * asideZ < room * room) {
        speed = traffic.speed(other) * Math.max(cosine, 0)
        return pathAlong(i) - traffic.front(car) + 0.6
      }
      i += 1
    }
    Double.PositiveInfinity
  }
}


private object CarBodies {
  /** squares of so many metres, as many along a side; what is farther falls on the same ones again */
  private inline val side = 20.0
  private inline val squares = 64
  private inline val longest = 14

  private def squareOf(x: Double, dx: Int, z: Double, dz: Int): Int =
    (Math.floor(x / side).toInt + dx & squares - 1) * squares + (Math.floor(z / side).toInt + dz & squares - 1)
}

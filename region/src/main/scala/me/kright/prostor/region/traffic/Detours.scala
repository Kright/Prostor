package me.kright.prostor.region.traffic

/** Brakes cars before [[TrafficObstacles]] and leads them round one that stands, over a lane beside their own if nobody comes on it. Those who go round are in the way of the others too. Without garbage.
 *
 * A [[Traffic]] shows it the way ahead of a car, piece by piece: [[begin]], [[look]], [[end]]. */
private[traffic] final class Detours(traffic: Traffic) {
  import Detours.*

  val told: TrafficObstacles = new TrafficObstacles
  /** by car: metres to the right of its lane */
  val aside: Array[Double] = new Array(traffic.count)
  /** those who are aside, as they are now, and by obstacle whose it is */
  private val passing = new TrafficObstacles
  private var owners = new Array[Int](16)
  /** seconds until one looks anew for a lane to go round on */
  private val rest = new Array[Double](traffic.count)
  /** where one goes: metres to the right of its lane */
  private val wanted = new Array[Double](traffic.count)

  /** of the car that is asked for: metres before its bumper that are free, how fast what ends them goes on, and whether one may go round it */
  private var free, speed = 0.0
  private var isStanding = false
  /** what stands on its lane: from where to where, metres from its axle in front; by how much one has to be aside of it; and where the first of it is */
  private var (first, last, left, right) = (0.0, 0.0, 0.0, 0.0)
  private var firstX, firstY, firstZ, firstWayX, firstWayZ = 0.0

  /** nothing is in the way of anybody, and nobody is beside his lane */
  def isIdle: Boolean = told.count == 0 && passing.count == 0

  /** once a step, before all */
  def place(): Unit = {
    passing.clear()
    var car = 0
    while (car < traffic.count) {
      if (aside(car) != 0) {
        val (wayX, wayZ) = (traffic.wayX(car), traffic.wayZ(car))
        val toMiddle = traffic.front(car) - traffic.length(car) / 2
        val before = passing.count
        passing.addLong(traffic.x(car) + wayX * toMiddle, traffic.y(car), traffic.z(car) + wayZ * toMiddle, wayX, wayZ, traffic.length(car), 2 * traffic.halfWidth(car), wayX * traffic.speed(car), wayZ * traffic.speed(car))
        if (owners.length < passing.count) owners = java.util.Arrays.copyOf(owners, 2 * passing.count).nn
        java.util.Arrays.fill(owners, before, passing.count, car)
      }
      car += 1
    }
  }

  def forget(car: Int): Unit = {
    aside(car) = 0
    wanted(car) = 0
    rest(car) = 0
  }

  /** whether [[look]] has to be asked for so many metres */
  def isNear(car: Int, metres: Double): Boolean =
    aside(car) != 0 || isOneNear(told, traffic.x(car), traffic.z(car), metres) || isOneNear(passing, traffic.x(car), traffic.z(car), metres)

  /** whether a car that begins there could not stop before what a program has put there */
  def isTaken(x: Double, z: Double): Boolean = isOneNear(told, x, z, stopsWithin)

  private def isOneNear(of: TrafficObstacles, x: Double, z: Double, metres: Double): Boolean = {
    var i = 0
    while (i < of.count) {
      if (Math.abs(of.x(i) - x) < metres + of.radius(i) && Math.abs(of.z(i) - z) < metres + of.radius(i)) return true
      i += 1
    }
    false
  }

  def begin(): Unit = {
    free = Double.PositiveInfinity
    speed = 0
    isStanding = false
    first = Double.PositiveInfinity
    last = Double.NegativeInfinity
    left = Double.PositiveInfinity
    right = Double.NegativeInfinity
  }

  /** A straight piece of the way ahead.
   *
   * @param from metres from the axle in front to its beginning; of the first one 0 or less */
  def look(car: Int, fromX: Double, fromY: Double, fromZ: Double, toX: Double, toZ: Double, from: Double): Unit = {
    val metres = Math.max(Math.sqrt((toX - fromX) * (toX - fromX) + (toZ - fromZ) * (toZ - fromZ)), 1e-6)
    val (wayX, wayZ) = ((toX - fromX) / metres, (toZ - fromZ) / metres)
    var i = 0
    while (i < told.count + passing.count) {
      val isTold = i < told.count
      val (of, k) = (if (isTold) told else passing, if (isTold) i else i - told.count)
      if ((isTold || owners(k) != car) && Math.abs(of.y(k) - fromY) < 3) {
        val along = of.velocityX(k) * wayX + of.velocityZ(k) * wayZ
        val stands = isTold && Math.abs(of.velocityX(k)) + Math.abs(of.velocityZ(k)) < standing
        var ahead = 0
        // now, and where it will be soon
        while (ahead < (if (stands) 1 else 2)) {
          val (x, z) = (of.x(k) + of.velocityX(k) * soon * ahead - fromX, of.z(k) + of.velocityZ(k) * soon * ahead - fromZ)
          val t = x * wayX + z * wayZ
          val far = from + t
          val back = if (from <= 0) traffic.length(car) + 2 - from else of.radius(k)
          if (t > -back && t < metres + of.radius(k)) {
            val room = of.radius(k) + traffic.halfWidth(car) + between
            val right = z * wayX - x * wayZ
            if (stands && Math.abs(right) < room) take(far, right - room, right + room, fromX + wayX * t, fromY, fromZ + wayZ * t, wayX, wayZ)
            if (Math.abs(right - aside(car)) < room) {
              val gap = far - of.radius(k) - traffic.front(car)
              if (far > 0 && gap < free) {
                free = gap
                speed = if (stands) 0 else Math.max(along, 0)
                isStanding = stands
              }
            }
          }
          ahead += 1
        }
      }
      i += 1
    }
  }

  private def take(far: Double, left: Double, right: Double, x: Double, y: Double, z: Double, wayX: Double, wayZ: Double): Unit = {
    if (far < first) {
      first = far
      firstX = x
      firstY = y
      firstZ = z
      firstWayX = wayX
      firstWayZ = wayZ
    }
    last = Math.max(last, far)
    this.left = Math.min(this.left, left)
    this.right = Math.max(this.right, right)
  }

  /** @return m/s² that it may take at most */
  def end(car: Int, now: Double, dt: Double): Double = {
    if (last < traffic.front(car) - traffic.length(car) - 1 || first > turnsOut) wanted(car) = 0
    else if (wanted(car) != 0) wanted(car) = if (wanted(car) < 0) Math.min(wanted(car), left) else Math.max(wanted(car), right)
    else {
      rest(car) -= dt
      if (now < slow + 1 && rest(car) <= 0) {
        rest(car) = 0.5
        wanted(car) = if (isOpen(car, left)) left else if (isOpen(car, right)) right else 0
      }
    }
    if (Math.abs(wanted(car)) > farthest) wanted(car) = 0
    val missing = wanted(car) - aside(car)
    aside(car) += Math.clamp(missing, -steep * now * dt, steep * now * dt)
    if (Math.abs(aside(car)) < 1e-3 && wanted(car) == 0) aside(car) = 0
    if (aside(car) == 0 && wanted(car) == 0) Traffic.behindOf(now, speed, if (isStanding) free - room else free)
    else {
      // as long as it is not beside what stands it goes as near to it as it needs to get there
      val gap = if (isStanding && wanted(car) != 0) free - Math.abs(missing) / steep + 2 else free
      Math.min(Traffic.behindOf(now, speed, gap), (slow - now) / 0.5)
    }
  }

  /** whether there is a lane so far to the right, or to the left, where the first of what stands is, and nobody on it who would meet the car */
  private def isOpen(car: Int, target: Double): Boolean =
    Math.abs(target) <= farthest && isAlone(car, target) && isLane(firstX - firstWayZ * target, firstY, firstZ + firstWayX * target)

  private def isAlone(car: Int, target: Double): Boolean = {
    val (wayX, wayZ) = (traffic.wayX(car), traffic.wayZ(car))
    val end = last + 12
    val seconds = end / slow + 1
    var other = 0
    while (other < traffic.count) {
      if (other != car && traffic.way(other) >= 0) {
        val (toX, toZ) = (traffic.x(other) - traffic.x(car), traffic.z(other) - traffic.z(car))
        val ahead = toX * wayX + toZ * wayZ
        if (Math.abs(toZ * wayX - toX * wayZ - target) < 2 && Math.abs(traffic.y(other) - traffic.y(car)) < 3) {
          val otherBase = traffic.base(other)
          val goes = ((traffic.x(other) - traffic.rearX(other)) * wayX + (traffic.z(other) - traffic.rearZ(other)) * wayZ) / otherBase * traffic.speed(other)
          if (ahead > -8 - Math.max(goes, 0) * 3 && ahead < end + Math.max(-goes, 0) * seconds) return false
        }
      }
      other += 1
    }
    true
  }

  /** over all of the net: asked twice a second by who waits */
  private def isLane(x: Double, y: Double, z: Double): Boolean = {
    val net = traffic.net
    var way = 0
    while (way < net.ways) {
      if (!net.isTurn(way)) {
        var i = net.first(way)
        while (i + 1 < net.first(way + 1)) {
          val (alongX, alongZ) = (net.x(i + 1) - net.x(i), net.z(i + 1) - net.z(i))
          val share = Math.clamp(((x - net.x(i)) * alongX + (z - net.z(i)) * alongZ) / Math.max(alongX * alongX + alongZ * alongZ, 1e-9), 0.0, 1.0)
          val (outX, outZ) = (net.x(i) + alongX * share - x, net.z(i) + alongZ * share - z)
          if (outX * outX + outZ * outZ < 1.4 * 1.4 && Math.abs(net.y(i) - y) < 3) return true
          i += 1
        }
      }
      way += 1
    }
    false
  }
}


private object Detours {
  /** metres, with its own length */
  private inline val stopsWithin = 40.0
  /** m/s: what is slower is gone round */
  private inline val standing = 0.7
  /** metres to the side of a lane */
  private inline val farthest = 4.2
  /** metres of air at the side of what one goes round: on the inside of a bend the rear takes most of it */
  private inline val between = 0.6
  /** metres before it from where on one goes aside */
  private inline val turnsOut = 16.0
  /** metres aside on a metre of way */
  private inline val steep = 0.55
  /** m/s of who goes round */
  private inline val slow = 5.0
  /** metres that one keeps to what stands, to be able to turn out before it */
  private inline val room = 4.0
  /** seconds */
  private inline val soon = 0.8
}

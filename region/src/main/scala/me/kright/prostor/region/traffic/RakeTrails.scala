package me.kright.prostor.region.traffic

/** Where the first axles of rakes have gone, so that all others go there too.
 *
 * @param traffic it may move to another net
 * @param longest metres of a rake */
final class RakeTrails(traffic: Traffic, longest: Double) {
  import RakeTrails.*

  /** a power of two: as many steps of the trail as the longest has */
  private val ring = Integer.highestOneBit((longest / step).toInt + 4) * 2
  /** where the first axle was, each half a metre: x, y, z, and the place of the last one in each ring */
  private val trail = new Array[Double](traffic.count * ring * 3)
  private val head = new Array[Int](traffic.count)
  private val renewed = new Array[Int](traffic.count)

  /** after the traffic has gone on */
  def follow(): Unit = {
    var rake = 0
    while (rake < traffic.count) {
      if (traffic.way(rake) >= 0) {
        if (renewed(rake) != traffic.lives(rake)) {
          renewed(rake) = traffic.lives(rake)
          begin(rake)
        }
        leaveTrail(rake)
      }
      rake += 1
    }
  }

  /** the axle of one that is `behind` metres after the first: x, y or z by `axis` */
  def of(rake: Int, behind: Double, axis: Int): Double = {
    val last = at(rake, 0)
    val since = Math.sqrt(square(traffic.x(rake) - trail(last)) + square(traffic.z(rake) - trail(last + 2)))
    val from = if (axis == 0) traffic.x(rake) else if (axis == 1) traffic.y(rake) else traffic.z(rake)
    if (behind <= since) from + (trail(last + axis) - from) * (behind / Math.max(since, 1e-6))
    else {
      val steps = (behind - since) / step
      val i = Math.min(steps.toInt, ring - 2)
      val (a, b) = (trail(at(rake, i) + axis), trail(at(rake, i + 1) + axis))
      a + (b - a) * (steps - i)
    }
  }

  private inline def at(rake: Int, back: Int): Int = (rake * ring + ((head(rake) - back) & (ring - 1))) * 3

  private def put(rake: Int, x: Double, y: Double, z: Double): Unit = {
    head(rake) = (head(rake) + 1) & (ring - 1)
    val i = at(rake, 0)
    trail(i) = x
    trail(i + 1) = y
    trail(i + 2) = z
  }

  /** it stands on one way at first, with all of its length */
  private def begin(rake: Int): Unit = {
    val (net, way) = (traffic.net, traffic.way(rake))
    var back = ring - 1
    while (back >= 0) {
      val here = traffic.along(rake) - back * step
      val i = net.pointAt(way, here)
      val share = (here - net.along(i)) / (net.along(i + 1) - net.along(i))
      put(rake, net.x(i) + (net.x(i + 1) - net.x(i)) * share, net.y(i) + (net.y(i + 1) - net.y(i)) * share, net.z(i) + (net.z(i + 1) - net.z(i)) * share)
      back -= 1
    }
  }

  private def leaveTrail(rake: Int): Unit = {
    var isGoing = true
    while (isGoing) {
      val last = at(rake, 0)
      val (x, y, z) = (traffic.x(rake) - trail(last), traffic.y(rake) - trail(last + 1), traffic.z(rake) - trail(last + 2))
      val far = Math.sqrt(x * x + z * z)
      if (far < step) isGoing = false
      else put(rake, trail(last) + x * step / far, trail(last + 1) + y * step / far, trail(last + 2) + z * step / far)
    }
  }
}


private object RakeTrails {
  private inline val step = 0.5

  private inline def square(value: Double): Double = value * value
}

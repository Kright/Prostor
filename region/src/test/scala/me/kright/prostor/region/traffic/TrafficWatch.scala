package me.kright.prostor.region.traffic

/** Counts what goes wrong at a junction: who is inside of whom, and who stands how long.
 *
 * @param x      and `z` of its middle, within so many metres of which it looks */
final class TrafficWatch(traffic: Traffic, x: Double, z: Double, within: Double) {
  /** seconds of all cars there, and of all pairs of them that lie over each other */
  var (ofCars, ofOverlaps) = (0.0, 0.0)
  /** the longest time that one has stood, seconds, and how often one has stood for more than 30 */
  var (longest, stoodLong) = (0.0, 0)
  /** seconds of all who stand */
  var ofStanding = 0.0
  /** cars that have gone through */
  var passed = 0
  private val stood = new Array[Double](traffic.count)
  private val wasThere = new Array[Boolean](traffic.count)
  private val lives = new Array[Int](traffic.count)

  def follow(dt: Double): Unit = {
    val there = Array.tabulate(traffic.count)(car => traffic.way(car) >= 0 && Math.hypot(traffic.x(car) - x, traffic.z(car) - z) < within)
    val cars = there.indices.filter(there(_))
    for (car <- there.indices) {
      if (lives(car) != traffic.lives(car)) {
        lives(car) = traffic.lives(car)
        stood(car) = 0
      } else if (wasThere(car) && !there(car)) passed += 1
      wasThere(car) = there(car)
      if (!there(car) || traffic.speed(car) > 0.3) stood(car) = 0 else {
        stood(car) += dt
        ofStanding += dt
        longest = Math.max(longest, stood(car))
        if (stood(car) > 30 && stood(car) - dt <= 30) stoodLong += 1
      }
    }
    ofCars += dt * cars.length
    for (i <- cars.indices; j <- 0 until i if areOver(cars(i), cars(j))) ofOverlaps += dt
  }

  /** upright boxes, 0.2 m smaller than the cars */
  def areOver(a: Int, b: Int): Boolean = Math.hypot(traffic.x(a) - traffic.x(b), traffic.z(a) - traffic.z(b)) < 26 && !isApart(a, b) && !isApart(b, a)

  /** along or across the first there is a gap between them */
  private def isApart(a: Int, b: Int): Boolean = {
    val (ownX, ownZ) = way(a)
    val (otherX, otherZ) = way(b)
    val (toX, toZ) = (middle(traffic.x(b), otherX, b) - middle(traffic.x(a), ownX, a), middle(traffic.z(b), otherZ, b) - middle(traffic.z(a), ownZ, a))
    val (cosine, sine) = (Math.abs(ownX * otherX + ownZ * otherZ), Math.abs(ownX * otherZ - ownZ * otherX))
    val (halfB, wideB) = (traffic.length(b) / 2 - 0.1, traffic.halfWidth(b) - 0.1)
    Math.abs(toX * ownX + toZ * ownZ) > traffic.length(a) / 2 - 0.1 + halfB * cosine + wideB * sine ||
      Math.abs(toX * ownZ - toZ * ownX) > traffic.halfWidth(a) - 0.1 + halfB * sine + wideB * cosine
  }

  private def way(car: Int): (Double, Double) = (traffic.wayX(car), traffic.wayZ(car))

  private def middle(axle: Double, way: Double, car: Int): Double = axle + way * (traffic.front(car) - traffic.length(car) / 2)

  /** seconds of overlap in a minute of one car */
  def overlap: Double = ofOverlaps / ofCars * 60

  def told: String = f"${ofCars / 60}%.0f minutes of cars, $passed gone through; over each other $overlap%.3f s in a minute of a car, $ofOverlaps%.0f s in all; standing ${100 * ofStanding / ofCars}%.0f %%, the longest $longest%.0f s, over 30 s $stoodLong times"
}


object TrafficWatch {
  /** one of twelve is a bus */
  def cars(net: TrafficNet, count: Int, onMetre: Double, seed: Long): Traffic = {
    def of(car: Double, bus: Double): Array[Double] = Array.tabulate(count)(i => if (i % 12 == 5) bus else car)
    new Traffic(net, count, onMetre, front = of(0.9, 2.7), base = of(2.6, 5.9), length = of(4.4, 12), seed, isOnRoad = true)
  }

  /** ten minutes after one that nobody counts */
  def tenMinutes(traffic: Traffic, x: Double, z: Double, within: Double): TrafficWatch = {
    val watch = new TrafficWatch(traffic, x, z, within)
    for (turn <- 0 until 660 * 20) {
      traffic.follow(0.05, x, z)
      if (turn >= 60 * 20) watch.follow(0.05)
    }
    watch
  }
}

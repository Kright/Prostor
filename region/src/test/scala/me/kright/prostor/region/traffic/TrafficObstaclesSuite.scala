package me.kright.prostor.region.traffic

import org.scalatest.funsuite.AnyFunSuite

class TrafficObstaclesSuite extends AnyFunSuite {
  private val net = TrafficTown.streets()
  private val step = 1 / 60.0

  private def cars(count: Int, seed: Long, onMetre: Double = 1): Traffic = {
    val made = new Traffic(net, count, onMetre, front = Array.fill(count)(0.9), base = Array.fill(count)(2.6), length = Array.fill(count)(4.4), seed, isOnRoad = true)
    made.fill(0, 0)
    made
  }

  /** metres between the sides of a car, 1.8 m wide, and the middle of something */
  private def gap(cars: Traffic, car: Int, x: Double, z: Double): Double = {
    val (wayX, wayZ) = (cars.wayX(car), cars.wayZ(car))
    val (toX, toZ) = (x - cars.x(car), z - cars.z(car))
    val (ahead, aside) = (toX * wayX + toZ * wayZ, Math.abs(toZ * wayX - toX * wayZ))
    val along = Math.max(ahead - cars.front(car), cars.front(car) - cars.length(car) - ahead)
    Math.hypot(Math.max(along, 0), Math.max(aside - 0.9, 0))
  }

  /** a car alone, on a lane that goes on for so long, and a place on it */
  private def alone(ahead: Double, isWanted: Traffic => Boolean = _ => true): (cars: Traffic, x: Double, y: Double, z: Double) = {
    val made = Iterator.from(1).map(seed => cars(1, seed)).find(cars => cars.way(0) >= 0 && !net.isTurn(cars.way(0)) && net.length(cars.way(0)) - cars.along(0) > ahead + 40 && isWanted(cars)).get
    val i = net.pointAt(made.way(0), made.along(0) + ahead)
    val share = (made.along(0) + ahead - net.along(i)) / (net.along(i + 1) - net.along(i))
    (made, net.x(i) + (net.x(i + 1) - net.x(i)) * share, net.y(i), net.z(i) + (net.z(i + 1) - net.z(i)) * share)
  }

  /** whether the net has a lane so far from a place, beside that of the car */
  private def hasLaneBeside(cars: Traffic): Boolean = {
    val lane = cars.way(0)
    val i = net.pointAt(lane, cars.along(0) + 30)
    (0 until net.ways).exists(way => way != lane && !net.isTurn(way) && (net.first(way) until net.first(way + 1) - 1).exists { k =>
      val (alongX, alongZ) = (net.x(k + 1) - net.x(k), net.z(k + 1) - net.z(k))
      val share = Math.clamp(((net.x(i) - net.x(k)) * alongX + (net.z(i) - net.z(k)) * alongZ) / (alongX * alongX + alongZ * alongZ), 0.0, 1.0)
      val far = Math.hypot(net.x(k) + alongX * share - net.x(i), net.z(k) + alongZ * share - net.z(i))
      far > 0.5 && far < 4.5
    })
  }

  test("a car brakes before what goes slower ahead of it, and follows it") {
    val (one, x, y, z) = alone(ahead = 40)
    val (wayX, wayZ) = (one.wayX(0), one.wayZ(0))
    var least = Double.PositiveInfinity
    for (i <- 0 until 600) {
      val along = 2.0 * i * step
      one.obstacles.clear()
      one.obstacles.add(x + wayX * along, y, z + wayZ * along, wayX * 2, wayZ * 2, radius = 0.9)
      one.follow(step, 0, 0)
      least = Math.min(least, gap(one, 0, x + wayX * along, z + wayZ * along) - 0.9)
    }
    assert(least > 1 && Math.abs(one.speed(0) - 2) < 0.5, s"$least, ${one.speed(0)}")
  }

  test("a car goes round what stands on its lane where there is one beside it, and comes back") {
    val (one, x, y, z) = alone(ahead = 30, hasLaneBeside)
    val lane = one.way(0)
    val far = one.along(0) + 30
    one.obstacles.add(x, y, z, 0, 0, radius = 0.9)
    var least = Double.PositiveInfinity
    var seconds = 0.0
    while (seconds < 40 && one.way(0) == lane && one.along(0) < far + 30) {
      one.follow(step, 0, 0)
      least = Math.min(least, gap(one, 0, x, z) - 0.9)
      seconds += step
    }
    assert(seconds < 25 && least > 0, s"$seconds s, $least m")
    val i = net.pointAt(one.way(0), one.along(0))
    val (wayX, wayZ) = ((net.x(i + 1) - net.x(i)) / (net.along(i + 1) - net.along(i)), (net.z(i + 1) - net.z(i)) / (net.along(i + 1) - net.along(i)))
    assert(Math.abs((one.x(0) - net.x(i)) * wayZ - (one.z(0) - net.z(i)) * wayX) < 0.05)
  }

  test("a car waits before what shuts the whole street, and goes on when it is gone") {
    val (one, x, y, z) = alone(ahead = 30)
    one.obstacles.addLong(x, y, z, one.wayZ(0), -one.wayX(0), length = 16, width = 1.8, velocityX = 0, velocityZ = 0)
    for (_ <- 0 until 1200) one.follow(step, 0, 0)
    assert(one.speed(0) < 0.05 && gap(one, 0, x, z) - 0.9 > 2)
    one.obstacles.clear()
    for (_ <- 0 until 300) one.follow(step, 0, 0)
    assert(one.speed(0) > 3)
  }

  test("what stands over a street or under it is in nobody's way") {
    val (one, x, y, z) = alone(ahead = 30)
    one.obstacles.add(x, y + 5, z, 0, 0, radius = 0.9)
    for (_ <- 0 until 480) one.follow(step, 0, 0)
    assert(one.speed(0) > 2)
  }

  test("a town full of cars passes wrecks at many places without a touch, and goes on") {
    val town = cars(150, seed = 4)
    // on lanes, far from each other
    val places = (0 until net.ways).filter(way => !net.isTurn(way) && net.length(way) > 80).zipWithIndex.collect { case (way, i) if i % 7 == 0 => net.pointAt(way, net.length(way) / 2) }
    val free = places.filter(i => (0 until town.count).forall(car => gap(town, car, net.x(i), net.z(i)) > 12))
    assert(free.length >= 3)
    for (i <- free) town.obstacles.add(net.x(i), net.y(i), net.z(i), 0, 0, radius = 0.9)
    var touches = 0
    var passed = 0
    for (frame <- 0 until 60 * 120) {
      town.follow(step, 0, 0)
      for (car <- 0 until town.count if town.way(car) >= 0; i <- free) {
        val metres = gap(town, car, net.x(i), net.z(i)) - 0.9
        if (metres < 0) touches += 1
        if (metres < 1.2) passed += 1
      }
    }
    assert(touches == 0 && passed > 100, s"$touches touches, $passed near")
  }

  test("what is far from all changes nothing, to the bit") {
    val (without, other) = (cars(150, seed = 4), cars(150, seed = 4))
    other.obstacles.add(9000, 20, 9000, 0, 0, radius = 2)
    for (_ <- 0 until 1200) {
      without.follow(step, 0, 0)
      other.follow(step, 0, 0)
    }
    assert(without.x.sameElements(other.x) && without.z.sameElements(other.z) && without.speed.sameElements(other.speed))
  }

  test("nobody appears where something stands") {
    val town = new Traffic(net, 300, 1, front = Array.fill(300)(0.9), base = Array.fill(300)(2.6), length = Array.fill(300)(4.4), seed = 6, isOnRoad = true)
    val i = net.first((0 until net.ways).maxBy(net.length))
    town.obstacles.add(net.x(i), net.y(i), net.z(i), 0, 0, radius = 30)
    town.fill(0, 0)
    assert(town.present > 100)
    for (car <- 0 until town.count if town.way(car) >= 0) assert(Math.hypot(town.x(car) - net.x(i), town.z(car) - net.z(i)) > 50)
  }

  test("one that is taken is gone, those behind it go on, and another comes elsewhere") {
    val town = cars(150, seed = 4)
    val taken = (0 until town.count).filter(town.way(_) >= 0).take(20)
    val (present, lives) = (town.present, taken.map(town.lives(_)))
    taken.foreach(town.take)
    town.take(taken.head)
    assert(town.present == present - 20 && taken.forall(town.way(_) == -1))
    town.hiddenFrom = 100
    for (_ <- 0 until 600) town.follow(step, 0, 0)
    assert(town.present > present - 5 && taken.zip(lives).exists((car, life) => town.lives(car) > life))
  }
}

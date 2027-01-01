package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.region.traffic.Traffic

/** Keeps cars, trams and people out of each other: no net knows of the others. Tells each how much of its way is free. */
final class Meetings(cars: Traffic, trams: Rakes, walkers: Traffic) {
  import Meetings.*

  /** seconds that a tram has waited for a car that does not go */
  private val waited = new Array[Double](trams.count)

  /** cars near enough to the eye to meet people there */
  private val near = new Array[Int](cars.count)

  def follow(eye: Pga3dPoint, dt: Double): Unit = {
    java.util.Arrays.fill(cars.free, Double.PositiveInfinity)
    java.util.Arrays.fill(trams.traffic.free, Double.PositiveInfinity)
    var tram = 0
    while (tram < trams.count) {
      if (trams.traffic.way(tram) >= 0) meet(tram, dt)
      tram += 1
    }
    meetWalkers(eye)
    if (cars.obstacles.count > 0) {
      stopBeforeObstacles(trams.traffic, halfWidth = 1.45, reach = 40)
      stopBeforeObstacles(walkers, halfWidth = 0.35, reach = 3)
    }
  }

  private def stopBeforeObstacles(who: Traffic, halfWidth: Double, reach: Double): Unit = {
    val obstacles = cars.obstacles
    var one = 0
    while (one < who.count) {
      if (who.way(one) >= 0) {
        val (wayX, wayZ) = (who.wayX(one), who.wayZ(one))
        var i = 0
        while (i < obstacles.count) {
          val (toX, toZ) = (obstacles.x(i) - who.x(one), obstacles.z(i) - who.z(one))
          val ahead = toX * wayX + toZ * wayZ - who.front(one)
          if (ahead > 0 && ahead - obstacles.radius(i) < reach && Math.abs(toX * wayZ - toZ * wayX) < obstacles.radius(i) + halfWidth && Math.abs(obstacles.y(i) - who.y(one)) < 3)
            who.free(one) = Math.min(who.free(one), ahead - obstacles.radius(i))
          i += 1
        }
      }
      one += 1
    }
  }

  private def meetWalkers(eye: Pga3dPoint): Unit = {
    java.util.Arrays.fill(walkers.free, Double.PositiveInfinity)
    var count = 0
    var car = 0
    while (car < cars.count) {
      if (cars.way(car) >= 0 && Math.abs(cars.x(car) - eye.x) < walkers.seenTo && Math.abs(cars.z(car) - eye.z) < walkers.seenTo) {
        near(count) = car
        count += 1
      }
      car += 1
    }
    var walker = 0
    while (walker < walkers.count) {
      if (walkers.way(walker) >= 0) {
        var i = 0
        while (i < count) {
          meetWalker(near(i), walker)
          i += 1
        }
      }
      walker += 1
    }
  }

  private inline def meetWalker(car: Int, walker: Int): Unit = {
    val (toX, toZ) = (walkers.x(walker) - cars.x(car), walkers.z(walker) - cars.z(car))
    if (Math.abs(toX) < 25 && Math.abs(toZ) < 25) {
      val (wayX, wayZ) = (cars.wayX(car), cars.wayZ(car))
      val ahead = toX * wayX + toZ * wayZ - cars.front(car)
      if (ahead > -cars.length(car)) {
        val aside = toX * wayZ - toZ * wayX
        if (Math.abs(aside) < 1.35) { if (ahead > 0) cars.free(car) = Math.min(cars.free(car), ahead - 0.8) }
        else if (Math.abs(aside) < 2.6 && cars.speed(car) > 1 && ahead < 3 + 2 * cars.speed(car)) {
          // one who is about to step before it waits
          val (goesX, goesZ) = (walkers.x(walker) - walkers.rearX(walker), walkers.z(walker) - walkers.rearZ(walker))
          if ((goesX * wayZ - goesZ * wayX) * aside < -0.3 * walkers.base(walker) * Math.abs(aside)) walkers.free(walker) = 0
        }
      }
    }
  }

  private def meet(tram: Int, dt: Double): Unit = {
    val own = trams.traffic
    val (x, z) = (own.x(tram), own.z(tram))
    var car = 0
    while (car < cars.count) {
      if (cars.way(car) >= 0 && Math.abs(cars.x(car) - x) < around && Math.abs(cars.z(car) - z) < around) {
        // the car goes into the tram: into one of the places along it
        val (wayX, wayZ) = (cars.wayX(car), cars.wayZ(car))
        var behind = 0.0
        while (behind < trams.shapes(tram).length - 1) {
          val (toX, toZ) = (trams.trailOf(tram, behind, 0) - cars.x(car), trams.trailOf(tram, behind, 2) - cars.z(car))
          val ahead = toX * wayX + toZ * wayZ
          val aside = Math.abs(toX * wayZ - toZ * wayX)
          if (ahead > cars.front(car) && ahead < 25 && aside < halfWidths) cars.free(car) = Math.min(cars.free(car), ahead - cars.front(car) - 2.5)
          behind += 2
        }
        // the tram goes into the car
        val (tramX, tramZ) = (own.wayX(tram), own.wayZ(tram))
        val (middleX, middleZ) = ((cars.x(car) + cars.rearX(car)) / 2 - x, (cars.z(car) + cars.rearZ(car)) / 2 - z)
        val ahead = middleX * tramX + middleZ * tramZ
        val aside = Math.abs(middleX * tramZ - middleZ * tramX)
        val halfAlong = Math.abs(wayX * tramX + wayZ * tramZ) * cars.length(car) / 2 + 0.9
        val halfAcross = Math.abs(wayX * tramZ - wayZ * tramX) * cars.length(car) / 2 + 0.9
        // who goes on before it is followed at a distance
        val gap = ahead - halfAlong - own.front(tram) + cars.speed(car) * Math.max(0, wayX * tramX + wayZ * tramZ) * 1.2
        if (ahead > 0 && ahead < 40 && aside < halfAcross + 1.25 && waited(tram) < patience) own.free(tram) = Math.min(own.free(tram), gap)
      }
      car += 1
    }
    waited(tram) = if (own.free(tram) < 4 && own.speed(tram) < 0.3) waited(tram) + dt else if (waited(tram) >= patience && waited(tram) < patience + 3) waited(tram) + dt else 0
  }
}


private object Meetings {
  private inline val around = 60.0
  /** of a tram and a car together, with a little between them */
  private inline val halfWidths = 2.3
  private inline val patience = 9.0
}

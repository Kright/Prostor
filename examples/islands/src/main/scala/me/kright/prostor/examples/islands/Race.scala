package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.Placement
import me.kright.prostor.nature.Noise

import scala.collection.immutable.ArraySeq

/** Ten rings around the great island, and how far a flight through them has come. */
final class Race(ground: Archipelago) {
  /** the start and the places of the rings, so high that from each to the next one the way is clear */
  private val places: ArraySeq[Pga3dPoint] = {
    val level = Pga3dPoint(1400, 0, -1317) +: Race.heights.indices.map { i =>
      val fromSouthToEast = Math.toRadians(170 + 33 * i)
      Pga3dPoint(Race.round * Math.sin(fromSouthToEast), 0, Race.round * Math.cos(fromSouthToEast))
    }
    val heights = (60.0 +: Race.heights).toArray
    for (_ <- 0 until 30; i <- 1 until level.size; step <- 0 to 20) {
      val share = step / 20.0
      val place = level(i - 1) + (level(i) - level(i - 1)) * share
      val hill = (for (dx <- -40 to 40 by 20; dz <- -40 to 40 by 20) yield ground.surface(place.x + dx, place.z + dz)).max
      // the nearer end is raised more
      val missing = Math.max(0, hill + 32 - Noise.mix(heights(i - 1), heights(i), share))
      heights(i - 1) += missing * (1 - share)
      heights(i) += missing * share
    }
    level.indices.map(i => Pga3dPoint(level(i).x, heights(i), level(i).z)).to(ArraySeq)
  }

  val rings: ArraySeq[Ring] = places.indices.tail.map { i =>
    val way = places(Math.min(i + 1, places.size - 1)) - places(i - 1)
    Ring(places(i), Pga3dVector(way.x, 0, way.z).normalizedByNorm)
  }.to(ArraySeq)

  private val start: Placement =
    Placement.at(places(0).x, places(0).y, places(0).z, yaw = Placement.anglesOf(places(1) - places(0)).yaw)

  var flight = newFlight
  var passed = 0
  var seconds = 0.0
  var isCrashed = false
  private var outOfTurnAt = Double.NegativeInfinity

  /** for some seconds after a flight through a ring that is not the next one */
  def isOutOfTurn: Boolean = !isWon && !isCrashed && seconds - outOfTurnAt < Race.secondsOfWords

  def isWon: Boolean = passed == rings.size

  /** `1:23.4` */
  def clock: String = {
    val tenths = Math.round(seconds * 10)
    f"${tenths / 600}%d:${tenths % 600 / 10}%02d.${tenths % 10}%d"
  }

  def next: Option[Ring] = rings.lift(passed)

  /** goes on from another place
   *
   * @param speed m/s */
  def fly(from: Placement, speed: Double = 70): Unit = {
    flight = new Flight(from, speed, ground)
    isCrashed = false
  }

  /** goes on from the beginning of the strip, on its wheels */
  def stand(runway: Runway): Unit = {
    val place = runway.point(along = 25 - runway.length / 2, aside = 0, up = 1.2)
    fly(Placement.at(place.x, place.y, place.z, runway.yaw, pitch = PlaneShape.standing), speed = 0)
    // the legs go in
    for (_ <- 0 until 480) flight.step(Stick.rest.copy(brake = 1), dt = 1.0 / 120)
  }

  def beginAnew(): Unit = {
    flight = newFlight
    passed = 0
    seconds = 0
    outOfTurnAt = Double.NegativeInfinity
    isCrashed = false
  }

  def step(stick: Stick, dt: Double): Unit = if (!isCrashed) {
    val from = flight.position
    flight.step(stick, dt)
    if (!isWon) seconds += dt
    val flown = rings.indexWhere(_.isPassed(from, flight.position), passed)
    if (flown == passed) {
      passed += 1
      outOfTurnAt = Double.NegativeInfinity
    } else if (flown > passed) outOfTurnAt = seconds
    isCrashed = flight.gear.nn.isBroken
  }

  /** along the flight at its start, and up by as much as the nose has to be over the way for the plane to stay at its height */
  def firstLook: Pga3dVector = start.pose.axisZ + Pga3dVector(0, 0.04, 0)

  /** where to look to come through the rings; away over the hills after the last one */
  def wayAhead: Pga3dVector = next match {
    case Some(ring) => (ring.center - flight.position).normalizedByNorm
    case None => Pga3dVector(flight.velocity.x, 25, flight.velocity.z).normalizedByNorm
  }

  private def newFlight: Flight = new Flight(start, speed = 70, ground)
}


private object Race {
  private inline val secondsOfWords = 4.0
  /** the way round the great island, over the straits, metres from its middle */
  val round = 1200.0
  /** how high the rings are at least */
  val heights: ArraySeq[Double] = ArraySeq(55, 45, 70, 45, 60, 90, 90, 70, 50, 45)
}

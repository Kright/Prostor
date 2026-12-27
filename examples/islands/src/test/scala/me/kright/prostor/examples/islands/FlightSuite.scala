package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.physics.{Pga3dForque, Pga3dVelocity}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTransform, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.engine.FrameInput
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.io.{Codec, Source}
import scala.util.Using

/** `dragonfly.tsv` is what the code of Dragonfly itself has given, in its axes: x to the right, −z ahead. */
class FlightSuite extends AnyFunSuite {
  private val dt = 1.0 / 120
  private val ahead = Pga3dVector(0, 0, 1)
  private val (states, path) = {
    val lines = Using.resource(Source.fromInputStream(getClass.getResourceAsStream("dragonfly.tsv").nn)(using Codec.UTF8))(_.getLines().toVector)
    val (before, after) = lines.tail.span(!_.startsWith("#"))
    (before.map(numbersOf), after.tail.map(numbersOf))
  }

  test("forces, moments and the law of the pilot are those of Dragonfly, but that the density steadies the nose once and not twice") {
    assert(states.size == 48)
    for (row <- states) {
      val flight = flightOf(height = row(0), row.slice(1, 5), velocity = vector(row, 5), turning = vector(row, 8))
      val stick = Stick(pitch = row(11), yaw = row(12), roll = row(13), throttle = row(14))
      val forque = flight.forque(stick)
      val friction = flight.body.transform.sandwich(flight.body.inertia(turningAlone(flight))) * 0.1

      val force = Pga3dForque.getLinearForce(forque)
      assert((force - vector(row, 18)).norm < 1e-4 * force.norm + 0.5, row)
      val velocity = flight.body.localB
      val density = Atmosphere.density(row(0))
      val steadyingTwice = Pga3dVector(Math.asin(-velocity.wy / (0.1 + flight.velocity.norm)), Math.asin(velocity.wx / (0.1 + flight.velocity.norm)), 0) *
        (5 * density * density * velocity.wz * velocity.wz)
      val old = vector(row, 21) + flight.body.transform.sandwich(steadyingTwice) * (1.22 / density - 1)
      val moment = forque + friction - Pga3dForque.force(flight.position, force)
      val difference = Pga3dVector(moment.wx, moment.wy, moment.wz) - old
      assert(difference.norm < 1e-4 * old.norm + 1, row)

      val asked = Pilot.stick(flight, vector(row, 15), throttle = 1)
      assert(Math.abs(asked.pitch - row(24)) < 1e-4 && Math.abs(asked.roll - row(25)) < 1e-4, row)
    }
  }

  test("half a minute of turns, a climb and a dive goes where it went in Dragonfly") {
    val flight = flightOf(height = 25, Vector(1, 0.05, 0, 0), velocity = Pga3dVector(0, 0, 70), turning = Pga3dVector.zero)
    for (row <- path) {
      for (_ <- 0 until 120) flight.step(Pilot.stick(flight, vector(row, 1), throttle = 0.9), dt)
      assert((flight.position - Pga3dPoint(0, 0, 0) - vector(row, 4)).norm < 6 && (flight.velocity - vector(row, 7)).norm < 1.2, s"after ${row(0)} s")
    }
  }

  test("numbers of the flight, 1000 m up: the top speed, the climb, a glide, a stall, a loop, a full turn") {
    val level = flown(60, throttle = 1)(flight => Pga3dVector(0, Math.clamp((1000 - flight.position.y) / 200 - flight.velocity.y / 40, -0.5, 0.5), 1))
    assertNear(level.velocity.norm, 113, 1)
    assertNear(level.position.y, 1000, 5)
    val climbing = flown(40, throttle = 1)(_ => Pga3dVector(0, 0.36, 1))
    assertNear(climbing.velocity.y, 21, 1)
    assertNear(climbing.velocity.norm, 78, 1.5)

    val stalled = newFlight
    val seen = ArraySeq.tabulate(120 * 12) { _ =>
      stalled.step(Stick(pitch = 1, roll = 0, yaw = 0, throttle = 0), dt)
      (stalled.velocity.norm, stalled.velocity.y, stalled.pose.axisZ.y)
    }
    assertNear(seen.map(_._1).min, 28, 1)
    assertNear(seen.map(_._2).min, -30, 1.5)
    assert(seen.map(_._3).max > 0.6 && seen.map(_._3).min < -0.4, "the nose has fallen")

    val looping = newFlight
    var seconds = 0.0
    var isOver = false
    var highest = 0.0
    while (seconds < 60 && !(isOver && looping.pose.axisY.y > 0.9)) {
      looping.step(Stick(pitch = 1, roll = 0, yaw = 0, throttle = 1), dt)
      seconds += dt
      isOver ||= looping.pose.axisY.y < -0.9
      highest = Math.max(highest, looping.position.y)
    }
    assertNear(seconds, 18.8, 1)
    assert(highest > 1250 && looping.position.y > 1000)

    val turning = newFlight
    var (turned, before, atStart) = (0.0, 0.0, 0.0)
    for (i <- 0 until 120 * 60) {
      val velocity = turning.velocity
      val heading = Math.atan2(-velocity.x, velocity.z)
      turned += Math.IEEEremainder(heading - before, 2 * Math.PI)
      before = heading
      if (i == 120 * 30) atStart = turned
      val right = Pga3dVector(-velocity.z, 0, velocity.x).normalizedByNorm
      turning.step(Pilot.stick(turning, (right + Pga3dVector(0, 0.35 - velocity.y / 15, 0)).normalizedByNorm, throttle = 1), dt)
    }
    assertNear(2 * Math.PI / ((turned - atStart) / 30), 21, 1)
    assertNear(turning.velocity.norm, 55, 2)
    assert(turning.velocity.y > -4)
  }

  test("after the mouse: the plane comes to where the camera looks and stays there") {
    for (look <- ArraySeq(Pga3dVector(-1, 0.1, 0.3), Pga3dVector(0.5, 0.3, 1), Pga3dVector(0.1, -0.2, -1)).map(_.normalizedByNorm)) {
      val (flight, hands, input) = (newFlight, new Hands, new FrameInput)
      var (widest, wings) = (0.0, 0.0)
      for (i <- 0 until 60 * 30) {
        fly(flight, hands, input, look)
        if (i > 60 * 15) {
          widest = Math.max(widest, Math.acos(flight.pose.axisZ.antiDotI(look)))
          wings = Math.max(wings, Math.abs(flight.pose.axisX.y))
        }
      }
      assert(widest < 0.06 && wings < 0.03, look)
    }
  }

  test("by the keys: a turned camera moves nothing of the plane") {
    val flights = ArraySeq(ahead, Pga3dVector(-1, 0, 0)).map { look =>
      val (flight, hands, input) = (newFlight, new Hands, new FrameInput)
      hands.steering = Steering.ByKeys
      input.keys.set(GLFW_KEY_D, isDown = true)
      for (_ <- 0 until 60) fly(flight, hands, input, look)
      flight
    }
    assert(flights(0).pose == flights(1).pose && flights(0).pose.axisX.y > 0.1)
  }

  test("a held key takes its own axis, the others go on after the mouse; a look around with the right button is none to fly to") {
    val (hands, input, flight) = (new Hands, new FrameInput, newFlight)
    val look = Pga3dVector(-0.1, 0.1, 1).normalizedByNorm
    hands.read(input, look, dt = 0)
    val free = hands.stick(flight)
    for ((key, held) <- ArraySeq(GLFW_KEY_W -> free.copy(pitch = -1), GLFW_KEY_S -> free.copy(pitch = 1), GLFW_KEY_A -> free.copy(roll = -1), GLFW_KEY_D -> free.copy(roll = 1),
      GLFW_KEY_Q -> free.copy(yaw = -1), GLFW_KEY_E -> free.copy(yaw = 1))) {
      input.keys.set(key, isDown = true)
      hands.read(input, look, dt = 0)
      assert(hands.stick(flight).equals(held))
      input.keys.set(key, isDown = false)
    }
    input.mouseButtons.set(GLFW_MOUSE_BUTTON_RIGHT, isDown = true)
    hands.read(input, Pga3dVector(1, 0, 0), dt = 0)
    assert(hands.stick(flight).equals(free))
  }

  test("another way of steering in flight makes no jerk while the camera looks ahead") {
    val (flight, hands, input) = (newFlight, new Hands, new FrameInput)
    for (_ <- 0 until 180) fly(flight, hands, input, flight.pose.axisZ)
    var quickest = (0.0, 0.0)
    for (key <- ArraySeq(GLFW_KEY_1, GLFW_KEY_2, GLFW_KEY_1, GLFW_KEY_2)) {
      input.keys.set(key, isDown = true)
      for (_ <- 0 until 120) {
        val before = (flight.velocity, flight.turning)
        fly(flight, hands, input, flight.pose.axisZ)
        input.begin()
        quickest = (Math.max(quickest._1, (flight.velocity - before._1).norm * 60), Math.max(quickest._2, (flight.turning - before._2).norm * 60))
      }
      input.keys.set(key, isDown = false)
    }
    assert(quickest._1 < 3 && quickest._2 < 0.02, s"$quickest m/s² and rad/s²")
  }

  test("who does not touch the mouse comes through the first ring") {
    val race = new Race(new Archipelago)
    val look = race.firstLook.normalizedByNorm
    while (race.seconds < 30) race.step(Pilot.stick(race.flight, look, throttle = 0.9), dt)
    assert(race.passed == 1 && !race.isCrashed)
  }

  test("the course can be flown by one who looks at the next ring half a second late, and by the game itself") {
    val race = new Race(new Archipelago)
    for (delay <- ArraySeq(0.0, 0.5); throttle <- ArraySeq(0.7, 0.9, 1.0)) {
      race.beginAnew()
      var look = race.flight.pose.axisZ
      while (race.seconds < 120 && !race.isWon && !race.isCrashed) {
        look = if (delay == 0) race.wayAhead else (look + (race.wayAhead - look) * (dt / delay)).normalizedByNorm
        race.step(Pilot.stick(race.flight, look, throttle), dt)
      }
      assert(race.isWon, s"$delay s late, throttle $throttle: ${race.passed} rings, crashed: ${race.isCrashed}")
    }
  }

  private def assertNear(value: Double, expected: Double, tolerance: Double): Unit = assert(Math.abs(value - expected) < tolerance, s"$value is not $expected")

  private def newFlight: Flight = new Flight(Placement.at(0, 1000, 0), speed = 70)

  private def flown(seconds: Int, throttle: Double)(look: Flight => Pga3dVector): Flight = {
    val flight = newFlight
    for (_ <- 0 until seconds * 120) flight.step(Pilot.stick(flight, look(flight).normalizedByNorm, throttle), dt)
    flight
  }

  /** a frame of 1/60 s */
  private def fly(flight: Flight, hands: Hands, input: FrameInput, look: Pga3dVector): Unit = {
    hands.read(input, look, 2 * dt)
    for (_ <- 0 until 2) flight.step(hands.stick(flight), dt)
  }

  private def flightOf(height: Double, turnThere: Vector[Double], velocity: Pga3dVector, turning: Pga3dVector): Flight = {
    val flight = newFlight
    // of a quaternion the axis goes over as any vector
    val norm = Math.sqrt(turnThere.map(it => it * it).sum)
    val (w, axis) = (turnThere(0) / norm, Pga3dVector(-turnThere(1), turnThere(2), -turnThere(3)) / norm)

    def turned(v: Pga3dVector): Pga3dVector = v + Pga3dVector.crossRightHanded(axis, Pga3dVector.crossRightHanded(axis, v) + v * w) * 2

    val rotor = Pga3dRotor.fromAxes(turned(Pga3dVector(1, 0, 0)), turned(Pga3dVector(0, 1, 0)), turned(Pga3dVector(0, 0, 1)))
    flight.body.transform = Pga3dTransform(Pga3dTranslator.addVector(Pga3dVector(0, height, 0)).geometric(rotor))
    val (speed, spin) = (flight.body.transform.reverseSandwich(velocity), flight.body.transform.reverseSandwich(turning))
    flight.body.localB = Pga3dVelocity.linear(speed) + Pga3dVelocity.angular(xy = spin.z, xz = -spin.y, yz = spin.x)
    flight
  }

  private def turningAlone(flight: Flight) = {
    val velocity = flight.body.localB
    velocity.copy(wx = 0, wy = 0, wz = 0)
  }

  private def numbersOf(line: String): Vector[Double] = line.split('\t').map(_.toDouble).toVector

  /** in our axes */
  private def vector(row: Vector[Double], at: Int): Pga3dVector = Pga3dVector(-row(at), row(at + 1), -row(at + 2))
}

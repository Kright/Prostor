package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.pga3d.physics.Pga3dVelocity
import me.kright.prostor.engine.FrameInput
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class RunwaySuite extends AnyFunSuite {
  private val dt = 1.0 / 120
  private val weight = 1400 * Flight.gravity
  private val ground = new Archipelago
  private val runway = Archipelago.runway

  test("the strip is level, the ways to both its ends are free, and neither the race nor a village lies on land that was changed for it") {
    for (along <- -430 to 430 by 10; aside <- -20 to 20 by 5) {
      val place = runway.point(along, aside)
      assert(Math.abs(ground.hills.height(place.x, place.z) - runway.middle.y) < 1e-9)
    }
    val treesTop = 17
    for (side <- ArraySeq(-1, 1); far <- 60 to 2500 by 20; aside <- -40 to 40 by 20) {
      val place = runway.point(side * (runway.length / 2 + far), aside)
      val top = ground.surface(place.x, place.z) + (if (ground.hills.height(place.x, place.z) > 4) treesTop else 0)
      assert(top < runway.middle.y + 20 + 0.03 * far, s"$far m from the end, $aside m aside")
    }
    val race = new Race(ground)
    val course = (race.flight.position +: race.rings.map(_.center)).sliding(2).flatMap(ends => (0 to 20).map(i => ends(0) + (ends(1) - ends(0)) * (i / 20.0)))
    assert(course.forall(it => runway.distance(it.x, it.z) > 250) && Archipelago.villages.forall(it => runway.distance(it.x, it.z) > 400))
  }

  test("a ray down to the land is as long as one that goes there by millimetres") {
    val random = new Random(3)
    for (_ <- 0 until 300) {
      val (x, z) = (random.between(-900.0, 900.0), random.between(-900.0, 900.0))
      val from = Pga3dPoint(x, ground.hills.height(x, z) + random.between(0.2, 0.5), z)
      val way = Pga3dVector(random.between(-0.3, 0.3), -1, random.between(-0.3, 0.3)).normalizedByNorm
      val slow = Iterator.iterate(0.0)(_ + 0.001).takeWhile { far => val at = from + way * far; at.y > ground.hills.height(at.x, at.z) && far < 1 }.size * 0.001
      assert(Math.abs(ground.distance(from, way, reach = 1) - Math.min(slow, 1)) < 0.02)
    }
  }

  test("at rest the wheels bear the weight, and for a minute the plane neither creeps nor trembles, on a slope with its brakes on too") {
    val race = standing()
    val gear = race.flight.gear.nn
    assert(Math.abs(gear.left.load + gear.right.load + gear.tail.load - weight) < 0.001 * weight)
    assert(Math.abs(gear.left.load - gear.right.load) < 1 && gear.tail.load > 0.2 * weight)
    val before = race.flight.position
    for (_ <- 0 until 120 * 60) {
      race.step(Stick.rest, dt)
      assert(race.flight.velocity.norm < 1e-3 && race.flight.turning.norm < 1e-3)
    }
    assert((race.flight.position - before).norm < 1e-3)

    val hill = (for (x <- -900 to 900 by 20; z <- -900 to 900 by 20 if isSlope(x, z)) yield (x.toDouble, z.toDouble)).head
    val parked = new Flight(Placement.at(hill._1, ground.hills.height(hill._1, hill._2) + 1.3, hill._2, pitch = PlaneShape.standing), speed = 0, ground)
    val brakes = Stick.rest.copy(brake = 1)
    fly(parked, seconds = 10)(_ => brakes)
    val there = parked.position
    fly(parked, seconds = 60)(_ => brakes)
    assert((parked.position - there).norm < 0.01 && !parked.gear.nn.isBroken)
  }

  test("a touch at 1 and at 4 m/s presses the legs in and is over within two seconds, one at 6 m/s breaks them") {
    val held = Stick(pitch = -0.3, roll = 0, yaw = 0, throttle = 0)
    for (falling <- ArraySeq(1.0, 4.0)) {
      val flight = overStrip(height = 1.2, speed = 46, falling, pitch = 0.1)
      var most = 0.0
      fly(flight, seconds = 2) { it =>
        most = Math.max(most, it.gear.nn.left.pressed)
        held
      }
      assert(!flight.gear.nn.isBroken && most > 0.03 * falling && most < 0.3, s"$falling m/s: $most m")
      val heights = for (_ <- 0 until 240) yield {
        flight.step(held, dt)
        flight.position.y
      }
      assert(heights.max - heights.min < 0.15, s"$falling m/s: it hops between ${heights.min} and ${heights.max}")
    }
    val broken = overStrip(height = 1.2, speed = 46, falling = 6, pitch = 0.1)
    fly(broken, seconds = 1)(_ => Stick.rest)
    assert(broken.gear.nn.isBroken)
  }

  test("the tip of a wing that touches lightly scrapes and slows the plane, and it falls back on its wheels; one that hits the ground breaks") {
    for (side <- ArraySeq(-1, 1)) {
      val (flight, level) = (overStrip(height = 1.6, speed = 15, bank = side * 0.36), overStrip(height = 1.05, speed = 15))
      var scraped = 0
      fly(flight, seconds = 3) { it =>
        if (it.gear.nn.scrapes) scraped += 1
        Stick.rest
      }
      fly(level, seconds = 3)(_ => Stick.rest)
      assert(scraped > 3 && !flight.gear.nn.isBroken && Math.abs(flight.pose.axisX.y) < 0.05)
      assert(flight.velocity.norm < level.velocity.norm - 0.1, s"${flight.velocity.norm} m/s after a scrape, ${level.velocity.norm} without")
    }
    val hit = overStrip(height = 5, speed = 60, falling = 5, bank = 1.2)
    fly(hit, seconds = 2)(_ => Stick.rest)
    assert(hit.gear.nn.isBroken)
  }

  test("water breaks it") {
    val flight = new Flight(Placement.looking(Pga3dPoint(2900, 6, 1500), Pga3dPoint(3000, 0, 1500)), speed = 60, ground)
    fly(flight, seconds = 3)(_ => Stick.rest)
    assert(flight.gear.nn.isBroken)
  }

  test("brakes stop it within a part of the strip, without them it rolls much farther") {
    val ways = for (brake <- ArraySeq(1.0, 0.0)) yield {
      val flight = overStrip(height = 1.2, speed = 40, pitch = 0.03)
      val from = flight.position
      fly(flight, seconds = 14)(_ => Stick(pitch = 0, roll = 0, yaw = 0, throttle = 0, brake))
      (flight.position - from).norm
    }
    assert(ways(0) > 150 && ways(0) < 350 && ways(1) > 1.2 * ways(0), ways)
  }

  test("the pedals turn it to their side at any speed, and it stays on its wheels") {
    for (speed <- ArraySeq(4.0, 12.0, 30.0); yaw <- ArraySeq(-1.0, 1.0)) {
      val flight = overStrip(height = 1.2, speed, pitch = 0.03)
      fly(flight, seconds = 2)(_ => Stick(0, 0, yaw, throttle = 0.02))
      val right = flight.velocity.antiDotI(Pga3dVector(-runway.ahead.z, 0, runway.ahead.x))
      assert(right * yaw > 0.05 * speed && !flight.gear.nn.scrapes && Math.abs(flight.pose.axisX.y) < 0.08, s"$speed m/s, $yaw: $right")
    }
  }

  test("thrown on land of any kind in any way it breaks or comes to rest, and is a number") {
    val random = new Random(7)
    for (_ <- 0 until 200) {
      val (x, z) = (random.between(-900.0, 900.0), random.between(-900.0, 900.0))
      val place = Placement.at(x, ground.surface(x, z) + random.between(0.5, 3.0), z, yaw = random.between(-3.0, 3.0), pitch = random.between(-1.5, 1.5), bank = random.between(-3.0, 3.0))
      val flight = new Flight(place, speed = random.between(0.0, 30.0), ground)
      fly(flight, seconds = 10)(_ => Stick.rest.copy(brake = 1))
      assert(flight.velocity.norm < 60 && flight.turning.norm < 15 && Math.abs(flight.position.y) < 1000, place)
    }
  }

  test("full throttle alone lifts it off long before the end of the strip, after the look and by the keys") {
    for (isByMouse <- ArraySeq(true, false)) {
      val race = standing()
      var seconds = 0.0
      while (race.flight.isOnWheels && seconds < 20) {
        val throttle = Math.min(1, 0.6 * seconds)
        race.step(if (isByMouse) Pilot.stick(race.flight, Sight.TakeOff.look.normalizedByNorm, throttle) else Stick(0, 0, 0, throttle), dt)
        seconds += dt
      }
      assert(runway.placeOf(race.flight.position).along < 50 && !race.isCrashed)
    }
  }

  test("a pilot of numbers takes off, flies around, comes down evenly, lands softly on the line and stops on the strip, from the menu's place before it too") {
    for (sight <- ArraySeq(Sight.TakeOff, Sight.Final)) {
      val race = standing()
      if (sight == Sight.Final) race.fly(Placement.looking(sight.place, sight.place + sight.look), sight.speed)
      val pilot = new FieldPilot(runway, isOnFinal = sight == Sight.Final)
      var (highest, seconds, fallen) = (0.0, 0, 0.0)
      while (seconds < 240 && !race.isCrashed && !(race.flight.landing != null && race.flight.velocity.norm < 0.05)) {
        for (_ <- 0 until 120) {
          if (race.flight.landing == null) fallen = -race.flight.velocity.y
          race.step(pilot.stick(race.flight), dt)
          if (sight == Sight.Final && seconds > 3 && race.flight.landing == null) assert(race.flight.turning.norm < 0.12, s"it swings at $seconds s")
        }
        highest = Math.max(highest, race.flight.position.y)
        seconds += 1
      }
      val place = runway.placeOf(race.flight.position)
      assert(!race.isCrashed && race.flight.landing != null && highest > 80, s"$sight: after $seconds s at $place")
      info(s"$sight: ${race.flight.landing.nn.words}, stands after $seconds s, ${runway.length / 2 - place.along} m before the end")
      assert(Math.abs(race.flight.landing.nn.falling - fallen) < 0.1)
      assert(race.flight.landing.nn.falling < 2 && Math.abs(place.aside) < 5 && place.along > -runway.length / 2 && place.along < 150)
    }
  }

  test("by the mouse: who looks where the menu begins, closes the throttle over the strip and raises the look slowly has landed") {
    val race = standing()
    race.fly(Placement.looking(Sight.Final.place, Sight.Final.place + Sight.Final.look), Sight.Final.speed)
    var (up, throttle, seconds) = (Sight.Final.look.y, Sight.Final.throttle, 0.0)
    while (seconds < 70 && !race.isCrashed && (race.flight.landing == null || race.flight.velocity.norm > 1)) {
      if (race.flight.position.y < runway.middle.y + 9 && !race.flight.isOnWheels) {
        throttle = Math.max(0, throttle - 0.6 * dt)
        up = Math.min(0.3, up + 0.06 * dt)
      }
      val brake = if (race.flight.landing != null) 1 else 0
      race.step(Pilot.stick(race.flight, (runway.ahead + Pga3dVector(0, up, 0)).normalizedByNorm, throttle).copy(brake = brake), dt)
      seconds += dt
    }
    val place = runway.placeOf(race.flight.position)
    assert(!race.isCrashed && race.flight.landing != null, s"at $place")
    info(race.flight.landing.nn.words)
    assert(race.flight.landing.nn.falling < 3 && Math.abs(place.aside) < 5 && place.along < runway.length / 2)
  }

  test("by the keys alone, each down or up for a tenth of a second at least, it lands from 40 m beside the menu's place and stops on the strip") {
    val race = standing()
    val from = Sight.Final.place + Pga3dVector(0, 0, 40)
    race.fly(Placement.looking(from, from + Sight.Final.look), Sight.Final.speed)
    val (hands, input) = (new Hands, new FrameInput)
    hands.steering = Steering.ByKeys
    hands.throttle = Sight.Final.throttle
    var frame = 0
    while (frame < 60 * 80 && !race.isCrashed && (race.flight.landing == null || race.flight.velocity.norm > 1)) {
      if (frame % 6 == 0) pressKeys(race.flight, input)
      hands.read(input, runway.ahead, 2 * dt)
      for (_ <- 0 until 2) race.step(hands.stick(race.flight), dt)
      frame += 1
    }
    val place = runway.placeOf(race.flight.position)
    assert(!race.isCrashed && race.flight.landing != null, s"at $place, ${race.flight.velocity}")
    info(s"${race.flight.landing.nn.words}, stands $place")
    assert(race.flight.landing.nn.falling < 3 && Math.abs(place.aside) < 15 && place.along < runway.length / 2)
  }

  /** what a player sees: how high, how fast, how the nose stands and where it goes */
  private def pressKeys(flight: Flight, input: FrameInput): Unit = {
    def hold(plus: Int, minus: Int, wanted: Double, dead: Double): Unit = {
      input.keys.set(plus, isDown = wanted > dead)
      input.keys.set(minus, isDown = wanted < -dead)
    }

    val place = runway.placeOf(flight.position)
    val (speed, height) = (flight.velocity.norm, flight.position.y - runway.middle.y - 1)
    val left = FieldPilot.touch - runway.length / 2 - place.along
    val isDown = flight.landing != null
    val falling = if (height < 9) 0.5 + 0.28 * height else FieldPilot.slope * speed + 0.2 * (height - FieldPilot.slope * left)
    val attack = flight.pose.axisZ.y - flight.velocity.y / speed
    val nose = if (isDown) 0.1 else attack - (falling + (falling + flight.velocity.y)) / speed
    val rising = flight.turning.antiDotI(flight.pose.axisX) * -1
    hold(GLFW_KEY_S, GLFW_KEY_W, nose - flight.pose.axisZ.y - 0.5 * rising, dead = 0.02)
    hold(GLFW_KEY_LEFT_SHIFT, GLFW_KEY_LEFT_CONTROL, if (height < 9) -1 else FieldPilot.speed - speed, dead = 1.5)

    val heading = flight.velocity.antiDotI(Pga3dVector(-runway.ahead.z, 0, runway.ahead.x)) / speed
    val aside = Math.clamp(-0.003 * place.aside - heading, -0.2, 0.2)
    val banked = -flight.pose.axisX.y * -1
    hold(GLFW_KEY_D, GLFW_KEY_A, if (isDown) 0 else 2 * aside - banked - 0.3 * flight.turning.antiDotI(flight.pose.axisZ), dead = 0.04)
    hold(GLFW_KEY_E, GLFW_KEY_Q, if (isDown) aside else 0, dead = 0.01)
    input.keys.set(GLFW_KEY_B, isDown = isDown)
  }

  private def isSlope(x: Double, z: Double): Boolean = {
    val steep = ground.hills.normal(x, z).y
    ground.hills.height(x, z) > 10 && steep > 0.975 && steep < 0.985
  }

  /** over the strip and along it, its velocity level but for the falling */
  private def overStrip(height: Double, speed: Double, falling: Double = 0, pitch: Double = PlaneShape.standing, bank: Double = 0): Flight = {
    val place = runway.point(-200, 0, up = height)
    val flight = new Flight(Placement.at(place.x, place.y, place.z, runway.yaw, pitch = pitch, bank = bank), speed = 0, ground)
    flight.body.localB = Pga3dVelocity.linear(flight.pose.reverseSandwich(runway.ahead * speed - Pga3dVector(0, falling, 0))).toBivector
    flight
  }

  private def standing(): Race = {
    val race = new Race(ground)
    race.stand(runway)
    race
  }

  private def fly(flight: Flight, seconds: Double)(stick: Flight => Stick): Unit =
    for (_ <- 0 until (seconds / dt).round.toInt) flight.step(stick(flight), dt)
}

package me.kright.prostor.examples.drift

import me.kright.prostor.engine.FrameInput
import me.kright.prostor.examples.sounds.Gamepad
import me.kright.prostor.model.Placement
import org.lwjgl.glfw.GLFW.*
import org.scalatest.funsuite.AnyFunSuite

class GamepadDriveSuite extends AnyFunSuite {
  private val dt = 1.0 / 240
  private val stick = GLFW_GAMEPAD_AXIS_LEFT_X
  private val go = GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER
  private val brake = GLFW_GAMEPAD_AXIS_LEFT_TRIGGER
  private val lock = 1 << GLFW_GAMEPAD_BUTTON_A

  private def drive(car: SlidingCar, seconds: Double, asked: DriverControls | Null): Unit = for (_ <- 0 until (seconds / dt).round.toInt) car.step(asked, dt)

  private def askedBy(buttons: Int, axes: (Int, Double)*): DriverControls | Null = {
    val pad = new Gamepad
    pad.hold(buttons, axes.toMap)
    new DriverHands().controls(new FrameInput, pad)
  }

  private def askedByKeys(keys: Int*): DriverControls | Null = {
    val input = new FrameInput
    keys.foreach(input.keys.set(_, isDown = true))
    new DriverHands().controls(input, new Gamepad)
  }

  private def carAt(speed: Double): SlidingCar = {
    val car = new SlidingCar
    while (car.velocity.norm < speed) car.step(DriverControls(throttle = 1, brake = 0, right = 0, isLocked = false), dt)
    car
  }

  test("all of a stick, a trigger and a button is the same to the bit as their keys") {
    val pairs = Seq(
      askedBy(0, go -> 1) -> askedByKeys(GLFW_KEY_W),
      askedBy(0, go -> 1, stick -> 1) -> askedByKeys(GLFW_KEY_W, GLFW_KEY_D),
      askedBy(lock, stick -> -1) -> askedByKeys(GLFW_KEY_A, GLFW_KEY_SPACE),
      askedBy(0) -> askedByKeys(),
      askedBy(1 << GLFW_GAMEPAD_BUTTON_LEFT_BUMPER, go -> 1) -> askedByKeys(GLFW_KEY_W, GLFW_KEY_RIGHT_SHIFT),
      askedBy(0, brake -> 1) -> askedByKeys(GLFW_KEY_S))
    val (byPad, byKeys) = (new SlidingCar, new SlidingCar)
    for ((ofPad, ofKeys) <- pairs) {
      drive(byPad, 1.5, ofPad)
      drive(byKeys, 1.5, ofKeys)
      assert(byPad.pose(1) == byKeys.pose(1) && byPad.velocity == byKeys.velocity)
    }
  }

  test("a stick near its middle and a trigger that is hardly touched ask for nothing: the car goes round by itself until it is driven") {
    val asked = askedBy(0, stick -> 0.1, go -> -0.8)
    assert(asked == null)
    val car = new SlidingCar
    drive(car, 1, asked)
    assert(!car.isDriven)
    drive(car, dt, askedBy(0, stick -> 0.5))
    assert(car.isDriven)
  }

  test("the more a stick is moved the more the way bends, at a walk and at any speed, and only near its end the front wheels slide") {
    val sticks = Seq(0.3, 0.45, 0.6, 0.75, 0.9)
    for (speed <- Seq(4.0, 8.0, 15.0, 25.0)) {
      val bends = for (moved <- sticks) yield {
        val car = carAt(speed)
        drive(car, 1, askedBy(0, stick -> moved))
        val before = car.velocity
        drive(car, 0.1, askedBy(0, stick -> moved))
        // m/s², to the right, which is -x
        val aside = (car.velocity - before) * 10
        (bend = Math.sqrt(aside.normSquare), slide = car.slideOf(Roadster.wheels.head).norm, steer = car.steered)
      }
      info(s"$speed m/s: " + bends.map(it => f"${it.bend}%.1f m/s², ${it.slide}%.1f m/s, ${it.steer}%.3f").mkString("; "))
      assert(bends(3).slide < 1, s"$speed m/s")
      assert(bends.zip(bends.tail).forall((less, more) => less.bend < more.bend), s"$speed m/s: $bends")
    }
  }

  test("a part of a trigger spins the wheels less, or brakes less") {
    val spins = for (pressed <- Seq(-0.2, 0.3, 1.0)) yield {
      val car = carAt(5)
      drive(car, 0.1, askedBy(0, go -> pressed))
      car.slideOf(Roadster.wheels.last).norm
    }
    assert(spins(0) < 0.4 * spins(2) && spins(0) < spins(1) && spins(1) < spins(2), spins.toString)
    val speeds = for (pressed <- Seq(-0.2, 0.3, 1.0)) yield {
      val car = carAt(15)
      drive(car, 1, askedBy(0, brake -> pressed))
      assert(car.isBraking && car.throttle == 0)
      car.velocity.norm
    }
    assert(speeds(0) > speeds(1) + 1 && speeds(1) > speeds(2) + 1, speeds.toString)
  }

  test("a thumb that is 0.15 s late holds a long slide by a part of the stick against it, for ten seconds") {
    val car = carAt(12)
    drive(car, 0.8, askedBy(0, stick -> 1, go -> 0.7))
    val late = scala.collection.mutable.Queue.fill(9)(0.0)
    var yaw = Placement.anglesOf(car.pose(1).axisZ).yaw
    val seen = for (_ <- 0 until 60 * 14) yield {
      val nose = car.pose(1).axisZ
      val turning = Math.IEEEremainder(Placement.anglesOf(nose).yaw - yaw, 2 * Math.PI) * 60
      yaw = Placement.anglesOf(nose).yaw
      // radians by which the car goes to the left of its nose, as it turns to the right
      val slide = Math.atan2(car.velocity.x * nose.z - car.velocity.z * nose.x, car.velocity.antiDotI(nose))
      late.enqueue(Math.clamp(1.5 * (0.5 - slide) - 0.4 * (turning - 0.75), -1.0, 1.0))
      drive(car, 4 * dt, askedBy(0, stick -> late.dequeue(), go -> 0.7))
      (slide = slide, moved = late.last)
    }
    val held = seen.drop(60 * 4)
    info(f"the slide is ${held.map(_.slide).min}%.2f to ${held.map(_.slide).max}%.2f, the stick ${held.map(_.moved).min}%.2f to ${held.map(_.moved).max}%.2f")
    assert(held.map(_.slide).min > 0.3 && held.map(_.slide).max < 1 && held.map(_.moved.abs).max < 0.9)
  }

  test("while the keys and a gamepad ask for something, whoever was moved last drives, and who lets go leaves it to the other") {
    val (input, pad, hands) = (new FrameInput, new Gamepad, new DriverHands)
    def frame(axes: (Int, Double)*)(keys: Int*): DriverControls = {
      input.begin()
      for (key <- DriverControls.keys) input.keys.set(key, isDown = keys.contains(key))
      pad.hold(0, axes.toMap)
      val asked = hands.controls(input, pad)
      if (asked == null) DriverControls.none else asked
    }

    assert(frame()() == DriverControls.none)
    assert(frame()(GLFW_KEY_W).throttle == 1)
    val byStick = frame(stick -> 0.8)(GLFW_KEY_W)
    assert(byStick.throttle == 0 && byStick.right > 0.5)
    assert(frame(stick -> 0.8)(GLFW_KEY_W) == byStick, "it is held")
    assert(frame(stick -> 0.8)(GLFW_KEY_W, GLFW_KEY_A) == DriverControls(throttle = 1, brake = 0, right = -1, isLocked = false))
    assert(frame(stick -> 0.8)(GLFW_KEY_A) == DriverControls(throttle = 0, brake = 0, right = -1, isLocked = false), "a thumb that is still does not take it back")
    assert(frame(stick -> 0.7)(GLFW_KEY_A).right > 0.3)
    assert(frame()(GLFW_KEY_A).right == -1)
    assert(frame(stick -> 0.7)().right > 0.3)
  }

  test("a button that was pressed in a menu does not lock the wheels when it is closed, until it is pressed again") {
    val (input, pad, noPad, hands) = (new FrameInput, new Gamepad, new Gamepad, new DriverHands)
    def isLocked(buttons: Int, hasMenu: Boolean = false): Boolean = {
      pad.hold(buttons, Map.empty)
      val asked = hands.controls(input, if (hasMenu) noPad else pad)
      asked != null && asked.isLocked
    }

    val seen = Seq(isLocked(lock, hasMenu = true), isLocked(lock), isLocked(lock), isLocked(0), isLocked(lock), isLocked(lock), isLocked(0))
    assert(seen == Seq(false, false, false, false, true, true, false))
  }
}

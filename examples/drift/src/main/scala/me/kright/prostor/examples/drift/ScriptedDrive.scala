package me.kright.prostor.examples.drift

import me.kright.prostor.engine.FrameInput
import me.kright.prostor.examples.sounds.Gamepad
import me.kright.prostor.examples.town.Town
import me.kright.prostor.model.Placement
import me.kright.prostor.sound.{SoundRecording, SoundWorld}

import scala.collection.immutable.ArraySeq

/** A drive for the ear, without a window, a card and a device.
 *
 * @param asked by the driver, from that second on */
final class ScriptedDrive(val seconds: Double, start: Placement, asked: ArraySeq[(from: Double, controls: DriverControls)]) {
  /** @param each is told the time, the car and its sound after each frame */
  def record(world: SoundWorld, view: DriftView, tuning: CarTuning = CarTuning(), each: (Double, SlidingCar, CarSound) => Unit = (_, _, _) => ()): SoundRecording = {
    val input = new FrameInput
    val car = new SlidingCar(Town.obstacles, start, Town.ground.height)
    val camera = new CarCamera(view, Town.obstacles)
    val sound = new CarSound(world, new Gearbox, Town.ground.surface, tuning)
    val noPad = new Gamepad
    val steps = 4
    SoundRecording.of(world, frames = (seconds * 60).toInt, dt = 1.0 / 60) { (frame, dt) =>
      val time = frame * dt
      val controls = asked.findLast(_.from <= time).get.controls
      for (_ <- 0 until steps) car.step(controls, dt / steps, sound.gearbox.speed)
      val pose = car.pose(1)
      camera.turn(input, noPad, pose, dt)
      sound.gearbox.follow(car, dt)
      sound.follow(car, pose, camera.pose(pose, car.seat(1)), view, dt)
      each(time, car, sound)
    }
  }
}


object ScriptedDrive {
  private val none = DriverControls.none

  /** From the avenue the car starts, pulls through three gears in the street of the gate, comes out on the square, slides round there for ten seconds and stops.
   * Who stands aside is on the square, and the houses are between at first. */
  val town: ScriptedDrive = new ScriptedDrive(26, Placement.at(5.2, 0, -127, yaw = 0.061), ArraySeq(
    (from = 0.0, controls = none),
    (from = 2.0, controls = none.copy(throttle = 1)),
    (from = 8.0, controls = none.copy(brake = 1)),
    (from = 9.5, controls = none.copy(right = 1)),
    (from = 10.1, controls = none.copy(throttle = 1, right = 1)),
    (from = 11.1, controls = none.copy(throttle = 1, right = -1)),
    (from = 11.9, controls = none.copy(throttle = 1, right = 1)),
    (from = 12.9, controls = none.copy(throttle = 1, right = -1)),
    (from = 13.7, controls = none.copy(throttle = 1, right = 1)),
    (from = 21.0, controls = none.copy(isLocked = true))))

  /** The engine alone, on the square: it idles, is tapped four times, rises slowly, is held at its limiter and falls back. */
  val rev: ScriptedDrive = {
    val clutched = none.copy(isClutched = true)
    val taps = ArraySeq(1.5 -> 0.12, 2.2 -> 0.12, 2.9 -> 0.2, 3.4 -> 0.25).flatMap((from, seconds) =>
      ArraySeq((from = from, controls = clutched.copy(throttle = 1)), (from = from + seconds, controls = clutched)))
    val rise = ArraySeq.tabulate(40)(i => (from = 4.8 + 0.1 * i, controls = clutched.copy(throttle = 0.31 + 0.21 * i / 39)))
    new ScriptedDrive(12, Placement.id, ArraySeq((from = 0.0, controls = clutched)) ++ taps ++ rise ++ ArraySeq((from = 8.8, controls = clutched.copy(throttle = 1)), (from = 10.0, controls = clutched)))
  }

  export town.{record, seconds}
}

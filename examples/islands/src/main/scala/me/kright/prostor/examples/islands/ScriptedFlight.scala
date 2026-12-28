package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dVector}
import me.kright.prostor.model.Placement
import me.kright.prostor.sound.{SoundRecording, SoundWorld}

/** Forty seconds for the ear, without a window, a card and a device: behind the plane as it takes off, beside the strip as it flies past, behind it again as it lands, and beside the place where it falls. */
final class ScriptedFlight(ground: Archipelago) {
  private val runway = Archipelago.runway
  private val race = new Race(ground)

  /** @param each is told the time, the race and the sound after each frame */
  def record(world: SoundWorld, each: (Double, Race, PlaneSound) => Unit = (_, _, _) => ()): SoundRecording = {
    val sound = new PlaneSound(world, ground)
    var pilot = new FieldPilot(runway, isOnFinal = false)
    SoundRecording.of(world, frames = (ScriptedFlight.seconds * 60).toInt, dt = 1.0 / 60) { (frame, dt) =>
      val time = frame * dt
      if (frame == 0) race.stand(runway)
      if (isAt(frame, ScriptedFlight.passing)) race.fly(Placement.looking(runway.point(-450, 0, up = 28), runway.point(0, 0, up = 28)), speed = 85)
      if (isAt(frame, ScriptedFlight.landing)) {
        val from = FieldPilot.touch - runway.length / 2 - 420
        race.fly(Placement.looking(runway.point(from, 0, up = 2 + 420 * FieldPilot.slope), runway.point(from + 100, 0, up = 2 + 420 * FieldPilot.slope)), speed = FieldPilot.speed)
        pilot = new FieldPilot(runway, isOnFinal = true)
      }
      if (isAt(frame, ScriptedFlight.falling)) race.fly(Placement.looking(runway.point(-130, 60, up = 60), runway.point(0, 60)), speed = 60)

      for (_ <- 0 until 2) race.step(stick(time, pilot), dt / 2)
      val rides = time < ScriptedFlight.passing || time >= ScriptedFlight.landing && time < ScriptedFlight.falling
      sound.follow(race, race.flight.pose, if (rides) behind else beside, rides, dt)
      each(time, race, sound)
    }
  }

  private def isAt(frame: Int, seconds: Double): Boolean = frame == (seconds * 60).toInt

  private def stick(time: Double, pilot: FieldPilot): Stick =
    if (time < ScriptedFlight.starting) Stick.rest.copy(brake = 1)
    else if (time < ScriptedFlight.passing) {
      val asked = pilot.stick(race.flight)
      asked.copy(throttle = Math.min(asked.throttle, (time - ScriptedFlight.starting) / 2.5))
    }
    else if (time < ScriptedFlight.landing) Pilot.stick(race.flight, runway.ahead + Pga3dVector(0, 0.03, 0), throttle = 0.95)
    else if (time < ScriptedFlight.falling) pilot.stick(race.flight)
    else Pilot.stick(race.flight, runway.ahead - Pga3dVector(0, 0.45, 0), throttle = 0.5)

  private def behind: Pga3dMotor = {
    val (place, ahead) = (race.flight.position, race.flight.pose.axisZ)
    val level = Pga3dVector(ahead.x, 0, ahead.z).normalizedByNorm
    Placement.looking(place - level * PlaneCamera.usual + Pga3dVector(0, 2.4, 0), place).pose
  }

  /** 30 m from the middle line, looking across it */
  private def beside: Pga3dMotor = Placement.looking(runway.point(20, 30, up = 1.7), runway.point(20, 0, up = 6)).pose
}


object ScriptedFlight {
  /** what begins when, seconds */
  val starting = 2.5
  val passing = 16.0
  val landing = 27.0
  val falling = 41.0
  val seconds = 47.0
}

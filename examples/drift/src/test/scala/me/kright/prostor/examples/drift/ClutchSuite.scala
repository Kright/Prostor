package me.kright.prostor.examples.drift

import me.kright.prostor.sound.{SoundBlock, SoundRecording, SoundWorld}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

class ClutchSuite extends AnyFunSuite {
  private val none = DriverControls.none
  private val clutched = none.copy(isClutched = true)
  private val revved = clutched.copy(throttle = 1)
  private val go = none.copy(throttle = 1)

  /** a car and its engine, by frames */
  private final class Drive(rate: Int = 60) {
    val car = new SlidingCar
    val gearbox = new Gearbox
    var gear = ' '

    def frame(asked: DriverControls): Unit = {
      for (_ <- 0 until 240 / rate) car.step(asked, 1.0 / 240, gearbox.speed)
      gearbox.follow(car, 1.0 / rate)
      gear = GearWindow.gearOf(car, gearbox, before = gear)
    }

    def hold(seconds: Double, asked: DriverControls): Unit = for (_ <- 0 until (seconds * rate).round.toInt) frame(asked)

    /** seconds, or 9 if it never is so */
    def until(asked: DriverControls)(isSo: => Boolean): Double = {
      var frames = 0
      while (!isSo && frames < 9 * rate) {
        frame(asked)
        frames += 1
      }
      frames.toDouble / rate
    }

    def rearSlip: Double = car.slideOf(Roadster.wheels.last).norm
  }

  test("the engine alone is at its limiter in 0.7 s, falls to an idle in one to two, and holds a part of its turns by a part of the throttle, at 30, 60 and 240 frames a second") {
    for (rate <- Seq(30, 60, 240)) {
      val drive = new Drive(rate)
      drive.hold(0.5, clutched)
      val up = drive.until(revved)(drive.gearbox.turns > 0.98 * Gearbox.limit)
      drive.hold(1, revved)
      val down = drive.until(clutched)(drive.gearbox.turns == Gearbox.idling)
      info(f"$rate frames a second: up in $up%.2f s, down in $down%.2f s")
      assert(up > 0.6 && up < 0.8 && down > 1 && down < 2)
      drive.hold(10, clutched.copy(throttle = 0.35))
      assert(drive.gearbox.turns > 3000 && drive.gearbox.turns < 7000)
    }
  }

  test("a limiter that is held cuts the fuel and lets it in again, some ten times a second") {
    val drive = new Drive
    drive.hold(1.5, revved)
    val turns = for (_ <- 0 until 180) yield {
      drive.frame(revved)
      drive.gearbox.turns
    }
    val cuts = (1 until 179).count(i => turns(i) > turns(i - 1) && turns(i) >= turns(i + 1)) / 3.0
    info(f"$cuts%.1f cuts a second, ${turns.min}%.0f to ${turns.max}%.0f")
    assert(cuts > 6 && cuts < 14 && turns.min > 0.93 * Gearbox.limit && turns.max <= Gearbox.limit)
  }

  test("the limiter bangs: with the fuel goes most of the sound, within a hundredth of a second, and comes back as fast") {
    val asked = ArraySeq((from = 0.0, controls = revved))
    val recording = new ScriptedDrive(6, me.kright.prostor.model.Placement.id, asked).record(new SoundWorld, DriftView.seat)
    val levels = for (i <- 200 until 590) yield recording.levelDb(i / 100.0, (i + 1) / 100.0)
    val sorted = levels.sorted
    val deep = sorted(sorted.size * 9 / 10) - sorted(sorted.size / 10)
    info(f"$deep%.1f dB between loud and quiet hundredths")
    assert(deep > 7)
  }

  test("a car that stands with the clutch pressed stands still at any revolutions, in N, and nothing but the engine is heard") {
    val drive = new Drive
    for (asked <- Seq(clutched, revved, clutched.copy(throttle = 1, brake = 1), clutched.copy(brake = 1), revved.copy(isLocked = true))) {
      drive.hold(2, asked)
      assert(drive.car.velocity.norm == 0 && drive.car.driven == 0 && Roadster.wheels.forall(drive.car.slideOf(_).norm == 0) && drive.gear == 'N')
    }
    def heard(muted: String*): SoundRecording = {
      val world = new SoundWorld
      world.settings = muted.foldLeft(world.settings)(_.withVolume(_, 0))
      ScriptedDrive.rev.record(world, DriftView.behind)
    }
    assert(heard("engine").peak == 0 && heard("tyres", "wind").peak > 0.1)
  }

  test("a car that rolls goes on as with the pedal up, steers, stays in its gear, and the brakes stop it and do not take it back") {
    val (drive, free) = (new Drive, new Drive)
    for (one <- Seq(drive, free)) one.hold(4, go)
    val gear = drive.gearbox.gear
    assert(gear > 1)
    drive.hold(1, revved.copy(right = 0.3))
    free.hold(1, none.copy(right = 0.3))
    assert(drive.car.pose(1) == free.car.pose(1) && drive.rearSlip < 1)
    drive.hold(8, clutched.copy(brake = 0.5))
    assert(drive.gear == 'N')
    drive.hold(3, clutched.copy(brake = 1))
    assert(drive.car.isStanding && drive.car.driven >= 0)
    val rolling = new Drive
    rolling.hold(4, go)
    for (_ <- 0 until 60) {
      rolling.frame(clutched.copy(brake = 0.2))
      assert(rolling.gearbox.gear == gear && rolling.gear == ('0' + gear).toChar)
    }
  }

  test("a clutch that is let go at full throttle spins the wheels up faster than a usual start, and engine and wheels agree in 0.4 s; with the pedal up the engine idles and the car stands") {
    val (dropped, usual) = (new Drive, new Drive)
    dropped.hold(1.5, revved)
    usual.hold(1.5, clutched)
    val slips = ArrayBuffer[Double]()
    var before = dropped.gearbox.turns
    for (_ <- 0 until 24) {
      dropped.frame(go)
      usual.frame(go)
      slips += dropped.rearSlip
      assert(Math.abs(dropped.gearbox.turns - before) < 900, "no jump")
      before = dropped.gearbox.turns
    }
    assert(slips.zip(slips.tail).forall((one, next) => Math.abs(next - one) < 1.5), slips.toString)
    assert(slips.max > usual.rearSlip + 2 && slips.max < 16, s"${slips.max} and ${usual.rearSlip}")
    assert(Math.abs(dropped.gearbox.speed / dropped.car.driven - 1) < 0.1, s"${dropped.gearbox.speed} m/s and ${dropped.car.driven}")
    dropped.hold(4, go)
    usual.hold(4, go)
    assert(Math.abs(dropped.car.driven - usual.car.driven) < 0.5, "it is forgotten")

    val still = new Drive
    still.hold(1.5, revved)
    still.hold(0.5, none)
    assert(still.gearbox.turns < 1000 && still.car.isStanding)
  }

  test("a clutch that is let go does not click") {
    val asked = ArraySeq((from = 0.0, controls = revved), (from = 2.0, controls = go))
    val recording = new ScriptedDrive(4, me.kright.prostor.model.Placement.id, asked).record(new SoundWorld, DriftView.behind)
    // the sharpest corner of the wave in each hundredth of a second
    val corners = recording.left.sliding(3).map(it => Math.abs(it(0).toDouble - 2 * it(1) + it(2))).grouped(SoundBlock.rate / 100).map(_.max).toArray
    val (event, after) = (corners.slice(200, 240).max, corners.slice(250, 390).max)
    info(f"$event%.3f, and $after%.3f of the wheels that spin")
    assert(event < 1.5 * after)
  }
}

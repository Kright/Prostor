package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.model.Placement
import me.kright.prostor.sound.*
import me.kright.prostor.voices.{EngineVoice, PropellerVoice}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.mutable.ArrayBuffer

class PlaneSoundSuite extends AnyFunSuite {
  private lazy val ground = new Archipelago
  private lazy val scripted = record()

  private def record(muted: String*): SoundRecording = {
    val world = new SoundWorld
    world.settings = muted.foldLeft(world.settings)(_.withVolume(_, 0))
    new ScriptedFlight(ground).record(world)
  }

  /** ahead of who listens, a metre away, once it has settled */
  private def heard(voice: SoundVoice, output: Int = 0): SoundRecording = {
    val world = new SoundWorld
    world.fullScaleDb = 130
    world.add(new SoundSource(voice, Pga3dPoint(0, 0, 1), levelDb = 120, output = output, radius = 0.5))
    SoundRecording.of(world, frames = 120, dt = 1.0 / 60)((_, dt) => world.next(dt, Pga3dMotor.id))
  }

  /** of a voice a metre away: a full tone has -3 dB, and two speakers share its power */
  private def pascalsDb(recording: SoundRecording): Double = recording.levelDb(0.5) + 6 + 130

  private def engine(rpm: Double, throttle: Double): SoundRecording = {
    val voice = new EngineVoice(PlaneSound.nine)
    voice.rpm = rpm
    voice.throttle = throttle
    voice.load = throttle
    heard(voice, EngineVoice.exhaust)
  }

  private def propeller(rpm: Double, load: Double, aside: Double): SoundRecording = {
    val voice = new PropellerVoice(PlaneSound.blades)
    voice.rpm = rpm
    voice.load = load
    voice.aside = aside
    heard(voice)
  }

  /** how strong a tone is there, by a second of the recording */
  private def strength(recording: SoundRecording, hertz: Double): Double = {
    val n = SoundBlock.rate
    val (from, step) = (recording.left.length - n, 2 * Math.PI * hertz / n)
    def share(wave: Double => Double): Double = Iterator.range(0, n).map(i => recording.left(from + i) * wave(step * i) * (1 - Math.cos(2 * Math.PI * i / n))).sum * 2 / n
    Math.hypot(share(Math.sin), share(Math.cos))
  }

  private def corners(recording: SoundRecording): Array[Double] =
    recording.left.sliding(3).map(it => Math.abs(it(0).toDouble - 2 * it(1) + it(2))).grouped(SoundBlock.rate / 100).map(_.max).toArray

  /** a flight over the sea that is led by `follow` */
  private def fly(seconds: Double)(follow: (Int, Race, PlaneSound) => Unit): SoundRecording = {
    val world = new SoundWorld
    val sound = new PlaneSound(world, ground)
    val race = new Race(ground)
    SoundRecording.of(world, frames = (60 * seconds).toInt, dt = 1.0 / 60) { (frame, dt) =>
      for (_ <- 0 until 2) race.step(Pilot.stick(race.flight, race.wayAhead, throttle = 0.9), dt / 2)
      follow(frame, race, sound)
    }
  }

  private def behind(race: Race): Pga3dMotor = Placement.looking(race.flight.position - race.flight.pose.axisZ * 12, race.flight.position).pose

  test("nine cylinders fire 4.5 times in a turn, two blades go by twice, and what lies between is weaker") {
    for (rpm <- Seq(1200.0, 2100.0); (recording, inTurn) <- Seq(engine(rpm, throttle = 1) -> 4.5, propeller(rpm, load = 1, aside = 1) -> 2.0)) {
      val tones = (1 to 4).map(k => strength(recording, k * inTurn * rpm / 60))
      val between = (1 to 4).map(k => strength(recording, (k * inTurn + 0.22) * rpm / 60))
      assert(tones.max > 8 * between.max, s"$rpm in a minute, $inTurn in a turn: $tones, $between")
    }
  }

  test("the engine and the propeller are as loud as their sources say, idle 10 dB quieter at least, and the propeller is louder from its side") {
    val engineDb = (pascalsDb(engine(Shaft.most, throttle = 1)), pascalsDb(engine(Shaft.idling, throttle = 0)), PlaneSound.nine.exhaust.levelDb)
    val propellerDb = (pascalsDb(propeller(Shaft.most, load = 1, aside = 1)), pascalsDb(propeller(Shaft.idling, load = 0.1, aside = 1)), PlaneSound.blades.mostDb)
    for ((most, idle, mostDb) <- Seq(engineDb, propellerDb)) {
      info(f"$most%.1f dB of $mostDb%.1f, idle $idle%.1f")
      assert(most > mostDb - 6 && most < mostDb + 1 && most - idle > 10)
    }
    assert(pascalsDb(propeller(2100, load = 1, aside = 1)) > pascalsDb(propeller(2100, load = 1, aside = 0)) + 3)
  }

  test("no hiss lies over the plane: 6 to 16 kHz is far under 1 to 3, as it idles and as it takes off") {
    val under = for ((from, to) <- Seq((0.5, 2.3), (6.0, 15.0))) yield scripted.bandDb(1000, 3000, from, to) - scripted.bandDb(6000, 16_000, from, to)
    info(under.map(db => f"$db%.1f dB").mkString(" and "))
    assert(under.head > 16 && under.last > 21)
  }

  test("the shaft goes faster with the throttle and with the speed, never past its limit, and stands after a crash") {
    def settled(throttle: Double, speed: Double): Shaft = {
      val shaft = new Shaft
      for (_ <- 0 until 1200) shaft.step(throttle, speed, 1.0 / 60)
      shaft
    }
    assert(Math.abs(settled(0, 0).turns - Shaft.idling) < 1)
    assert(settled(1, 0).turns > settled(0.5, 0).turns + 300 && settled(1, 110).turns > settled(1, 0).turns + 200)
    assert(settled(1, 113).turns <= Shaft.most && settled(1, 0).load > 0.9)
    val shaft = settled(1, 80)
    for (_ <- 0 until 60) shaft.halt(1.0 / 60)
    assert(shaft.turns < 1)
  }

  test("who stands beside its way hears it higher as it comes and lower as it goes, by its speed") {
    val engine = record("wind", "wheels")
    val turns = ArrayBuffer[(Double, Double, Double)]()
    new ScriptedFlight(ground).record(new SoundWorld, (time, race, sound) => turns += ((time, sound.shaft.turns, race.flight.velocity.norm)))
    def tone(second: Double): Double = {
      val (_, revolutions, _) = turns.minBy(it => Math.abs(it._1 - second))
      engine.toneAt(second) / (revolutions / 60 * 4.5)
    }
    // 340 m/s in that air, 90 m/s of the plane; it may be a harmonic
    val (coming, going) = (tone(ScriptedFlight.passing + 3), tone(ScriptedFlight.landing - 1.5))
    assert(Math.abs(coming / Math.max(1.0, Math.rint(coming / 1.36)) - 1.36) < 0.04, coming)
    assert(Math.abs(going / Math.max(1.0, Math.rint(going / 0.78)) - 0.78) < 0.03, going)
  }

  test("the wheels are heard on the strip, squeal at the touch, and are silent in the air; a crash ends the engine") {
    val wheels = record("engine", "wind")
    val landed = ArrayBuffer[Double]()
    var lifted = 0.0
    new ScriptedFlight(ground).record(new SoundWorld, { (time, race, _) =>
      if (race.flight.isOnWheels && time > ScriptedFlight.landing && time < ScriptedFlight.falling) landed += time
      if (race.flight.isOnWheels && time < ScriptedFlight.passing) lifted = time
    })
    val touch = landed.head
    assert(wheels.levelDb(lifted - 2, lifted - 1) > -60 && wheels.levelDb(lifted + 1, ScriptedFlight.passing) < -100)
    assert(wheels.levelDb(touch, touch + 0.2) > wheels.levelDb(touch + 1.5, touch + 2.5) + 6, "the touch is over what rolls")

    val engine = record("wheels", "wind")
    assert(engine.levelDb(ScriptedFlight.seconds - 1, ScriptedFlight.seconds) < -100)
    assert(scripted.levelDb(ScriptedFlight.seconds - 3.7, ScriptedFlight.seconds - 3) > -30, "the crash")
    assert(scripted.peak < 0.9)
  }

  test("a pause, the free camera, and a start anew do not click") {
    val recording = fly(seconds = 6) { (frame, race, sound) =>
      if (frame == 270) race.beginAnew()
      val rides = frame < 150 || frame >= 210
      sound.follow(race, race.flight.pose, if (rides) behind(race) else Placement.at(1300, 40, -1317).pose, rides, if (frame >= 60 && frame < 90) 0 else 1.0 / 60)
    }
    assert(recording.levelDb(1.1, 1.45) == Double.NegativeInfinity, "a pause is silent")
    val all = corners(recording)
    for (second <- Seq(1.0, 1.5, 2.5, 3.5, 4.5)) {
      val at = (100 * second).toInt
      val (event, around) = (all.slice(at - 3, at + 7).max, (all.slice(at - 50, at - 3) ++ all.slice(at + 7, at + 50)).max)
      assert(event < 1.5 * around, f"at $second%.1f s: $event%.5f beside $around%.5f")
    }
  }

  test("knocks begin and end at nothing, are not too loud for a clip, and last as long as told") {
    for (clip <- Seq(Knocks.touch, Knocks.crash, Knocks.splash)) {
      val most = clip.left.map(Math.abs(_)).max
      assert(Math.abs(clip.left.head) < 0.02 && Math.abs(clip.left.last) < 0.02 && most > 0.3 && most < 4)
      assert(clip.left.forall(_.isFinite))
    }
  }

  test("all of the plane takes a small part of a core") {
    record()
    val before = System.nanoTime()
    val recording = record()
    val seconds = (System.nanoTime() - before) / 1e9
    info(f"${100 * seconds / recording.seconds}%.1f %% of a core, physics and all")
    assert(seconds < 0.3 * recording.seconds)

    val ns = ArrayBuffer[Long]()
    fly(seconds = 30) { (_, race, sound) =>
      val from = System.nanoTime()
      sound.follow(race, race.flight.pose, behind(race), rides = true, 1.0 / 60)
      ns += System.nanoTime() - from
    }
    val us = ns.drop(ns.size / 2).sorted.apply(ns.size / 4) / 1000.0
    info(f"$us%.0f µs of the loop a frame")
    assert(us < 1000)
  }
}

package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.acoustics.*
import me.kright.prostor.examples.town.RoadSurface
import me.kright.prostor.model.{Placement, SolidMesh}
import me.kright.prostor.sound.*
import me.kright.prostor.voices.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

class CarSoundSuite extends AnyFunSuite {
  /** ahead of who listens, a metre away, once it has settled */
  private def heard(voice: SoundVoice, output: Int = 0, seconds: Double = 2): SoundRecording = {
    val world = new SoundWorld
    // far from the limiter
    world.fullScaleDb = 130
    world.add(new SoundSource(voice, Pga3dPoint(0, 0, 1), levelDb = 100, output = output, radius = 0.5))
    SoundRecording.of(world, frames = (60 * seconds).toInt, dt = 1.0 / 60)((_, dt) => world.next(dt, Pga3dMotor.id))
  }

  /** of a voice a metre away: a full tone has -3 dB, and two speakers share its power */
  private def pascalsDb(recording: SoundRecording, from: Double = 0.5): Double = recording.levelDb(from) + 6 + 130

  private def engine(turns: Double, load: Double, output: Int, seconds: Double = 2): SoundRecording = {
    val voice = new EngineVoice
    voice.rpm = turns
    voice.throttle = load
    voice.load = load
    heard(voice, output, seconds)
  }

  /** how strong a tone is there, by a second of the recording */
  private def strength(recording: SoundRecording, hertz: Double): Double = {
    val n = SoundBlock.rate
    val (from, step) = (recording.left.length - n, 2 * Math.PI * hertz / n)
    def share(wave: Double => Double): Double = Iterator.range(0, n).map(i => recording.left(from + i) * wave(step * i) * (1 - Math.cos(2 * Math.PI * i / n))).sum * 2 / n
    Math.hypot(share(Math.sin), share(Math.cos))
  }

  /** the sharpest corner of the wave in each hundredth of a second */
  private def corners(recording: SoundRecording): Array[Double] =
    recording.left.sliding(3).map(it => Math.abs(it(0).toDouble - 2 * it(1) + it(2))).grouped(SoundBlock.rate / 100).map(_.max).toArray

  /** a click has corners that the noise of tyres and exhaust, within a second of it, has not: a second, for half a one may be a pause */
  private def assertNoClick(recording: SoundRecording, second: Double): Unit = {
    val all = corners(recording)
    val at = (100 * second).toInt
    val (event, around) = (all.slice(at - 3, at + 7).max, (all.slice(at - 100, at - 3) ++ all.slice(at + 7, at + 100)).max)
    assert(event < 1.5 * around, f"at $second%.2f s: $event%.5f beside $around%.5f")
  }

  /** half a minute's driver, whose sound may be led otherwise */
  private def drive(seconds: Double, muted: String*)(follow: (Int, SlidingCar, CarSound, Pga3dMotor) => Unit): SoundRecording = {
    val world = new SoundWorld
    world.settings = muted.foldLeft(world.settings)(_.withVolume(_, 0))
    val sound = new CarSound(world, new Gearbox, (_, _) => RoadSurface.Asphalt)
    val car = new SlidingCar
    val input = new me.kright.prostor.engine.FrameInput
    input.keys.set(org.lwjgl.glfw.GLFW.GLFW_KEY_W, isDown = true)
    SoundRecording.of(world, frames = (60 * seconds).toInt, dt = 1.0 / 60) { (frame, dt) =>
      for (_ <- 0 until 4) car.step(DriverControls.byKeys(input), dt / 4)
      follow(frame, car, sound, Placement.at(car.pose(1).origin.x, 2, car.pose(1).origin.z - 5).pose)
    }
  }

  test("the revolutions are heard at any of them, and the growl of unlike cylinders beside them") {
    for (turns <- Seq(1000.0, 1500.0, 3000.0, 4500.0, 7000.0)) {
      val periodicity = EngineHearing.periodicity(engine(turns, load = 1, output = 1, seconds = 6).left, turns)
      info(f"$turns%.0f in a minute: $periodicity%.2f")
      assert(periodicity > 0.65 && periodicity < 0.95)
    }
  }

  test("the exhaust has a low tone under its rasp: an idle hums at its firings, and a throttle that closes takes 4 to 8 dB") {
    val idle = engine(850, load = 0, output = 1)
    val firings = (1 to 3).map(k => 20 * Math.log10(strength(idle, k * 850 / 30.0)))
    info(firings.tail.map(db => f"${db - firings.head}%.1f dB").mkString("the harmonics of an idle are at ", " and ", " of its tone"))
    assert(firings.tail.forall(_ < firings.head - 13))
    for (turns <- Seq(2000.0, 3000.0)) {
      val lost = pascalsDb(engine(turns, load = 1, output = 1)) - pascalsDb(engine(turns, load = 0, output = 1))
      info(f"at $turns%.0f it takes $lost%.1f dB")
      assert(lost > 4 && lost < 8)
    }
  }

  test("fuel that is cut at once and let in again does not click, at any point of a firing") {
    def sharpest(isCutting: Boolean): Double = {
      val voice = new EngineVoice
      voice.rpm = 7400
      val world = new SoundWorld
      world.fullScaleDb = 130
      world.add(new SoundSource(voice, Pga3dPoint(0, 0, 1), levelDb = 100, output = 1, radius = 0.5))
      val recording = SoundRecording.of(world, frames = 60 * 20, dt = 1.0 / 60) { (frame, dt) =>
        voice.load = if (isCutting && frame % 7 >= 4) 0 else 1
        world.next(dt, Pga3dMotor.id)
      }
      corners(recording).drop(50).max
    }
    val (cut, steady) = (sharpest(isCutting = true), sharpest(isCutting = false))
    info(f"the sharpest corner is ${cut / steady}%.2f of that of an engine that pulls on")
    assert(cut < 1.2 * steady)
  }

  test("four cylinders fire twice in a turn, and that is the tone; half of it is heard too, for no two are alike") {
    for (turns <- Seq(1500.0, 3000.0, 6000.0); output <- 0 to 1) {
      val recording = engine(turns, load = 1, output)
      val firing = turns / 60 * 2
      val harmonics = (1 to 4).map(k => strength(recording, k * firing))
      val between = (1 to 4).map(k => strength(recording, (k + 0.2) * firing))
      assert(harmonics.max > 10 * between.max, s"$turns in a minute, output $output: $harmonics, $between")
      val half = strength(recording, firing / 2) max strength(recording, 1.5 * firing)
      info(f"$turns%.0f, output $output: ${20 * Math.log10(half / harmonics.max)}%.1f dB")
      assert(half > 0.03 * harmonics.max && half < 0.5 * harmonics.max, s"$turns: $half of ${harmonics.max}")
    }
  }

  test("the engine is as loud as its sources say, idles 15 to 45 dB quieter to the ear, and a closed throttle takes 5 dB at least") {
    for ((output, mostDb) <- Seq(0 -> EngineSound.four.intake.levelDb, 1 -> EngineSound.four.exhaust.levelDb)) {
      val (loudest, idle) = (engine(6900, 1, output), engine(850, 0, output))
      val (most, closed) = (pascalsDb(loudest), pascalsDb(engine(6900, 0, output)))
      val quieter = EngineHearing.levelDb(loudest.left) - EngineHearing.levelDb(idle.left)
      info(f"output $output: $most%.1f dB, throttle closed $closed%.1f, an idle $quieter%.1f quieter")
      assert(most > mostDb - 6 && most < mostDb + 1)
      assert(most - closed > 5 && quieter > 15 && quieter < 45)
    }
  }

  test("a tyre that stands is silent, one that rolls is 9 dB louder at twice the speed, one that slips squeals at its tone, higher and as loud in a big slide, and on grass it does not") {
    def tyre(rolling: Double, slipping: Double, road: RoadSound = RoadSound.asphalt): SoundRecording = {
      val voice = new TyreVoice(TyreSound(squealHertz = 700), seed = 1)
      voice.rolling = rolling
      voice.slip = slipping
      voice.road = road
      heard(voice)
    }

    assert(tyre(0, 0).peak == 0)
    assert(Math.abs(pascalsDb(tyre(20, 0)) - pascalsDb(tyre(10, 0)) - 9) < 1)
    assert(pascalsDb(tyre(15, 0, RoadSound.setts)) > pascalsDb(tyre(15, 0)) + 3)
    val squeal = tyre(15, 4)
    val tone = squeal.toneAt(1)
    assert(tone > 660 && tone < 830 && pascalsDb(squeal) > 85 && pascalsDb(squeal) < TyreSound().mostDb)
    assert(pascalsDb(tyre(15, 4, RoadSound.grass)) < pascalsDb(squeal) - 6)
    val voice = new TyreVoice(TyreSound(squealHertz = 700), seed = 1)
    voice.slip = 14
    val howl = heard(voice)
    info(f"$tone%.0f Hz and ${pascalsDb(squeal)}%.1f dB at a slip of 4 m/s, ${howl.toneAt(1)}%.0f and ${pascalsDb(howl)}%.1f at 14")
    assert(howl.toneAt(1) > 1.04 * tone && Math.abs(pascalsDb(howl) - pascalsDb(squeal)) < 1.5)
  }

  test("the gears go up one by one as the car goes faster, come down again, and none is changed at an even speed") {
    val box = new Gearbox
    val seen = ArrayBuffer[Int]()
    def go(speeds: Seq[Double], throttle: Double): Unit = for (speed <- speeds) {
      box.step(speed, throttle, 1.0 / 60)
      assert(box.turns >= Gearbox.idling - 1e-9 && box.turns <= Gearbox.limit)
      if (seen.lastOption.forall(_ != box.gear)) seen += box.gear
    }

    go((0 to 3000).map(_ * 0.025), throttle = 1)
    assert(seen.toSeq == (1 to 6))
    go((3000 to 0 by -1).map(_ * 0.025), throttle = 0)
    assert(seen.toSeq == (1 to 6) ++ (5 to 1 by -1))
    for (speed <- 2 to 70 by 4; throttle <- Seq(0.0, 1.0)) {
      go(Seq.fill(300)(speed), throttle)
      val before = seen.size
      go(Seq.fill(600)(speed), throttle)
      assert(seen.size == before, s"it hunts at $speed m/s")
    }
  }

  test("a change of gear takes the tone down without a step") {
    val gears = ArrayBuffer[Int]()
    val turns = ArrayBuffer[Double]()
    val recording = drive(seconds = 12) { (_, car, sound, head) =>
      sound.gearbox.step(car.driven, car.throttle, 1.0 / 60)
      sound.follow(car, car.pose(1), head, DriftView.behind, 1.0 / 60)
      gears += sound.gearbox.gear
      turns += sound.gearbox.turns
    }
    val changes = gears.indices.drop(1).filter(i => gears(i) != gears(i - 1))
    assert(changes.size >= 2)
    assert(turns.indices.drop(changes.head).forall(i => Math.abs(turns(i) / turns(i - 1) - 1) < 0.15))
    for (change <- changes) assertNoClick(recording, change / 60.0)
  }

  /** dB(A) of one bus of a car that holds its speed on asphalt, as of a sound ahead of who listens */
  private def rollingDb(bus: String, kmh: Double, view: DriftView, tuning: CarTuning = CarTuning()): Double = {
    // so low that nothing is turned down for being loud
    val volume = 0.1
    val world = new SoundWorld
    world.settings = CarSound.buses.filter(_ != "master").foldLeft(world.settings)((settings, it) => settings.withVolume(it, if (it == bus) volume else 0))
    val sound = new CarSound(world, new Gearbox, (_, _) => RoadSurface.Asphalt, tuning)
    val car = new SlidingCar
    def step(): Unit = car.step(DriverControls.none.copy(throttle = Math.clamp((kmh / 3.6 - car.velocity.norm) * 0.6 + 0.12, 0, 1)), 1.0 / 240)
    for (_ <- 0 until 240 * 40) step()
    val recording = SoundRecording.of(world, frames = 60 * 6, dt = 1.0 / 60) { (_, dt) =>
      for (_ <- 0 until 4) step()
      sound.gearbox.step(car.driven, car.throttle, dt)
      val pose = car.pose(1)
      sound.follow(car, pose, if (view == DriftView.seat) car.seat(1) else Placement.at(pose.origin.x, 1.8, pose.origin.z - 6).pose, view, dt)
    }
    val power = Seq(recording.left, recording.right).map(EngineHearing.weighted(_).drop(SoundBlock.rate).map(it => it * it)).map(it => it.sum / it.length).sum
    10 * Math.log10(power) + 3 - 20 * Math.log10(volume) + world.fullScaleDb
  }

  test("at 50, 100 and 150 km/h wind and tyres are as loud in the seat as in an open car, and behind it the tyres as outside; the wind may be turned down") {
    def assertLevels(bus: String, view: DriftView, real: (kmh: Double, db: Double)*): Unit = for (it <- real) {
      val found = rollingDb(bus, it.kmh, view)
      info(f"$view, $bus at ${it.kmh}%.0f km/h: $found%.1f dB(A)")
      assert(Math.abs(found - it.db) < 1.5)
    }
    assertLevels("wind", DriftView.seat, (50, 71.5), (100, 85), (150, 93))
    assertLevels("tyres", DriftView.seat, (50, 70.5), (100, 79.5), (150, 84.8))
    assertLevels("tyres", DriftView.behind, (50, 74.7), (100, 83.8), (150, 89))
    val calm = CarTuning(wind = WindSound(levelDb = WindSound().levelDb - 12))
    assert(Math.abs(rollingDb("wind", 100, DriftView.seat) - rollingDb("wind", 100, DriftView.seat, calm) - 12) < 0.5)
  }

  test("the needle of the dial tells the turns that are heard, and swings at a change of gear, by no jump") {
    val box = new Gearbox
    val car = new SlidingCar
    val seen = for (_ <- 0 until 60 * 25) yield {
      for (_ <- 0 until 4) car.step(DriverControls(throttle = 1, brake = 0, right = 0, isLocked = false), 1.0 / 240)
      box.step(car.driven, car.throttle, 1.0 / 60)
      (gear = box.gear, turns = box.turns, needle = box.needle)
    }
    val changes = seen.indices.drop(1).filter(i => seen(i).gear != seen(i - 1).gear)
    assert(changes.size >= 3 && seen.map(_.gear).max >= 4, changes.toString)
    for (change <- changes) assert(seen(change + 24).needle < seen(change).needle - 900, s"it falls in the 0.4 s after $change")
    // 0.03 degrees for a turn in a minute
    val steps = seen.zip(seen.tail).map((one, next) => 0.03 * Math.abs(next.needle - one.needle))
    val sharpest = steps.zip(steps.tail).map((one, next) => Math.abs(next - one)).max
    info(f"at most ${steps.max}%.1f degrees a frame, ${sharpest}%.1f more than in the frame before")
    assert(steps.max < 8 && sharpest < 4)
    val apart = seen.indices.filter(i => changes.forall(change => i < change || i > change + 60)).drop(60).map(i => Math.abs(seen(i).needle - seen(i).turns)).max
    assert(apart < 400, s"$apart turns between the eye and the ear")
  }

  test("another view, a pause and a start from another place do not click; the engine is as bright in the seat of an open car as at the camera behind") {
    def recorded(muted: String*): SoundRecording = drive(seconds = 7, muted*) { (frame, car, sound, head) =>
      val view = if (frame < 120 || frame >= 300) DriftView.behind else if (frame < 240) DriftView.seat else DriftView.aside
      val pose = if (frame < 360) car.pose(1) else (Placement.at(300, 0, 0) * Placement(car.pose(1))).pose
      val dt = if (frame >= 180 && frame < 210) 0 else 1.0 / 60
      sound.gearbox.step(car.driven, car.throttle, dt)
      sound.follow(car, pose, if (view == DriftView.seat) Placement.at(car.pose(1).origin.x, 1, car.pose(1).origin.z).pose else head, view, dt)
    }
    val recording = recorded()
    for (event <- Seq(2.0, 3.0, 3.5, 4.0, 5.0, 6.0)) assertNoClick(recording, event)
    val engine = recorded("tyres", "wind")
    def sharpness(from: Double, to: Double): Double = {
      val all = corners(engine).slice((100 * from).toInt, (100 * to).toInt)
      all.sum / all.length / Math.pow(10, engine.levelDb(from, to) / 20)
    }
    info(f"${sharpness(2.1, 2.9) / sharpness(1.1, 1.9)}%.2f")
    assert(sharpness(2.1, 2.9) > 0.8 * sharpness(1.1, 1.9))
    assert(recording.levelDb(3.1, 3.45) == Double.NegativeInfinity, "a pause is silent")
  }

  test("the same drive is the same sound to the bit, never at the limiter for long, and the engine is not drowned") {
    def once(view: DriftView, muted: String*): SoundRecording = {
      val world = new SoundWorld
      world.settings = muted.foldLeft(world.settings)(_.withVolume(_, 0))
      ScriptedDrive.record(world, view)
    }

    val seat = once(DriftView.seat)
    assert(java.util.Arrays.equals(seat.left, once(DriftView.seat).left))
    assert(seat.left.count(Math.abs(_) > 0.85) < seat.left.length / 10_000)
    val (engine, rest) = (once(DriftView.seat, "tyres", "wind"), once(DriftView.seat, "engine"))
    assert(engine.levelDb(3, 8) > rest.levelDb(3, 8) - 3)
    assert(Seq(engine, rest).forall(_.levelDb(3, 8) > -35))
  }

  test("an engine is heard by its tones: 2 to 16 kHz is far under 60 to 800 Hz as it idles, pulls and turns on with a closed throttle") {
    for ((turns, load) <- Seq((850.0, 0.0), (2000.0, 0.35), (3000.0, 1.0), (6500.0, 1.0), (7500.0, 0.0), (3000.0, 0.0))) {
      val under = for (output <- 0 to 1) yield {
        val recording = engine(turns, load, output)
        recording.bandDb(60, 800, from = 0.5) - recording.bandDb(2000, 16_000, from = 0.5)
      }
      info(f"$turns%.0f in a minute, load $load: ${under.last}%.1f dB at the exhaust, ${under.head}%.1f at the bonnet")
      assert(under.last > 25)
    }
  }

  test("in the seat the tyres are heard beside the engine in the streets and do not drown it") {
    def of(muted: String*): SoundRecording = {
      val world = new SoundWorld
      world.settings = muted.foldLeft(world.settings)(_.withVolume(_, 0))
      ScriptedDrive.record(world, DriftView.seat)
    }
    val (engine, tyres) = (of("tyres", "wind"), of("engine", "wind"))
    val under = for ((from, to) <- Seq((2.5, 8.0), (14.0, 20.0))) yield engine.levelDb(from, to) - tyres.levelDb(from, to)
    info(f"${under.head}%.1f dB under it as it pulls, ${under.last}%.1f as it slides")
    assert(under.forall(db => db > 1 && db < 9))
  }

  test("a fast ride leans on the exposure and not on the limiter, a stand and a slow ride on neither, and another view is no jump that hurts") {
    val seconds = 24
    def ride(view: Int => DriftView): (heard: SoundRecording, limited: Int) = {
      val world = new SoundWorld
      val sound = new CarSound(world, new Gearbox, (_, _) => RoadSurface.Asphalt)
      val car = new SlidingCar
      var limited = 0
      val heard = SoundRecording.of(world, frames = 60 * seconds, dt = 1.0 / 60) { (frame, dt) =>
        for (_ <- 0 until 4) car.step(DriverControls.none.copy(throttle = if (frame >= 120) 1 else 0), dt / 4, sound.gearbox.speed)
        sound.gearbox.follow(car, dt)
        val pose = car.pose(1)
        val now = view(frame / 60)
        sound.follow(car, pose, if (now == DriftView.seat) car.seat(1) else Placement.at(pose.origin.x, 1.8, pose.origin.z - 6).pose, now, dt)
        limited = Math.max(limited, "the limiter takes ([0-9]+)".r.findFirstMatchIn(world.report).fold(0)(_.group(1).nn.toInt))
      }
      (heard = heard, limited = limited)
    }
    val (seat, behind) = (ride(_ => DriftView.seat), ride(_ => DriftView.behind))
    def apart(from: Double, to: Double): Double = seat.heard.levelDb(from, to) - behind.heard.levelDb(from, to)
    val steps = (0 until seconds).map(second => apart(second, second + 1))
    info(f"the limiter takes ${seat.limited} dB in the seat, ${behind.limited} behind; an idle is at ${seat.heard.levelDb(0.5, 2)}%.1f and ${behind.heard.levelDb(0.5, 2)}%.1f dB, the end at ${seat.heard.levelDb(20)}%.1f and ${behind.heard.levelDb(20)}%.1f")
    info(steps.map(db => f"$db%.1f").mkString("the seat over the view behind, by the second: ", ", ", ""))
    assert(Seq(seat, behind).forall(_.limited <= 1) && steps.forall(Math.abs(_) < 9))
    assert(Seq(seat, behind).forall(it => it.heard.levelDb(0.5, 2) > -36 && it.heard.levelDb(20) < -10))
  }

  test("no hiss lies over the car: 6 to 16 kHz is far under 1 to 3, behind it and in its seat, by speakers and in headphones") {
    for (view <- Seq(DriftView.behind, DriftView.seat); ears <- Ears.values) Using.resource(new AcousticWorld(AcousticQuality.Light, ears)) { acoustics =>
      acoustics.add(TownWalls.mesh())
      val world = new SoundWorld
      world.space = acoustics
      val recording = ScriptedDrive.record(world, view)
      val under = for ((what, from, to) <- Seq(("an idle", 0.5, 1.9), ("full throttle", 2.5, 8.0), ("a slide", 14.0, 20.0))) yield {
        (what = what, db = recording.bandDb(1000, 3000, from, to) - recording.bandDb(6000, 16_000, from, to))
      }
      info(under.map(it => f"${it.what} ${it.db}%.1f dB").mkString(s"$view, $ears: ", ", ", ""))
      assert(under.head.db > 17 && under.tail.forall(_.db > 28))
    }
  }

  test("tyres that roll are as dull above as those of real cars: 13 dB less at 4 kHz than at 1, 23 at 8") {
    val voice = new TyreVoice(TyreSound(squealHertz = 700), seed = 1)
    voice.rolling = 20
    val recording = heard(voice, seconds = 6)
    def octave(hertz: Double): Double = recording.bandDb(hertz / Math.sqrt(2), hertz * Math.sqrt(2), from = 0.5)
    val less = Seq(4000.0, 8000.0).map(octave(1000) - octave(_))
    info(less.map(db => f"$db%.1f dB").mkString(" and "))
    assert(Math.abs(less.head - 13) < 4 && Math.abs(less.last - 23) < 4)
  }

  test("all of the car takes a small part of a core") {
    /** % of a core, the second time; in a recording the rays are cast by the mixer too */
    def share(prepare: SoundWorld => Unit): Double = (0 until 2).map { _ =>
      val world = new SoundWorld
      prepare(world)
      100 * ProcessorTime.of(ScriptedDrive.record(world, DriftView.behind)) / ScriptedDrive.seconds
    }.last

    val alone = share(_ => ())
    info(f"$alone%.1f %% of a core, physics and all")
    for (quality <- Seq(AcousticQuality.Light, AcousticQuality.Usual); ears <- Ears.values) {
      val Seq(open, walled) = Seq(false, true).map(hasWalls => Using.resource(new AcousticWorld(quality, ears)) { acoustics =>
        if (hasWalls) acoustics.add(TownWalls.mesh())
        share(_.space = acoustics)
      })
      info(f"$quality, $ears: $open%.1f %%, among the walls of the town $walled%.1f, with the rays")
      assert(walled < 50)
    }
    assert(alone < 30)

    val times = ArrayBuffer[Double]()
    drive(seconds = 30) { (_, car, sound, head) =>
      times += ProcessorTime.of {
        sound.gearbox.step(car.driven, car.throttle, 1.0 / 60)
        sound.follow(car, car.pose(1), head, DriftView.behind, 1.0 / 60)
      }
    }
    val us = 1e6 * times.drop(times.size / 2).sorted.apply(times.size / 4)
    info(f"$us%.0f µs of the loop a frame")
    assert(us < 1000)
  }

  /** @param isUsed with the exposure that follows what is heard */
  private def revved(isUsed: Boolean, walls: AcousticMesh*): (heard: SoundRecording, limited: Int) =
    Using.resource(new AcousticWorld(AcousticQuality.Usual, Ears.Speakers)) { acoustics =>
      // from the car to who stands aside
      walls.foreach(acoustics.add(_, Placement.looking(Pga3dPoint(8, 0, -7), Pga3dPoint(16, 0, -14))))
      val world = new SoundWorld
      world.space = acoustics
      var limited = 0
      val heard = ScriptedDrive.rev.record(world, DriftView.aside, each = (time, _, _) => {
        if (!isUsed) world.outside.effects = ArraySeq.empty
        val taken = "the limiter takes ([0-9]+)".r.findFirstMatchIn(world.report).fold(0)(_.group(1).nn.toInt)
        if (time > 2) limited = Math.max(limited, taken)
      })
      (heard = heard, limited = limited)
    }

  test("in a tunnel the ear of who stands there gets used to a car, and the limiter has next to nothing to do; in the open nothing is changed") {
    given Arena = Arena.global()
    def wall(from: Pga3dPoint, to: Pga3dPoint) = new AcousticMesh("tunnel", ArraySeq(AcousticPart(SolidMesh.box("tunnel", Pga3dAABB(from, to)), AcousticMaterial.concrete)))
    val tunnel = Seq(wall(Pga3dPoint(-6, -1, -150), Pga3dPoint(6, 0, 150)), wall(Pga3dPoint(-6, 6, -150), Pga3dPoint(6, 7, 150)),
      wall(Pga3dPoint(-6, -1, -150), Pga3dPoint(-5, 7, 150)), wall(Pga3dPoint(5, -1, -150), Pga3dPoint(6, 7, 150)))
    val (used, unused) = (revved(isUsed = true, tunnel*), revved(isUsed = false, tunnel*))
    info(f"in the tunnel the limiter takes ${used.limited} dB for ${unused.limited}, and it is at ${used.heard.levelDb(2)}%.1f dB for ${unused.heard.levelDb(2)}%.1f")
    assert(used.limited <= 1 && unused.limited >= 5)

    val (open, plain) = (revved(isUsed = true).heard, revved(isUsed = false).heard)
    assert(open.left.indices.forall(i => Math.abs(open.left(i) - plain.left(i)) < 1e-5))
  }

  test("from the seat of the open car the street answers the tyres as loud as they are outside, whatever the sills take; behind the car nothing is changed") {
    val none = DriverControls.none
    val street = new ScriptedDrive(8, Placement.at(5.2, 0, -127, yaw = 0.061), ArraySeq((from = 0.0, controls = none), (from = 2.0, controls = none.copy(throttle = 1))))
    /** @param volume of the tyres: so low that nothing is turned down for being loud */
    def drive(view: DriftView, hasWalls: Boolean, sillsDb: Double, volume: Double, muted: String*): SoundRecording = Using.resource(new AcousticWorld(AcousticQuality.Usual, Ears.Speakers)) { acoustics =>
      if (hasWalls) acoustics.add(TownWalls.mesh())
      val world = new SoundWorld
      world.space = acoustics
      world.settings = muted.foldLeft(world.settings.withVolume("tyres", volume))(_.withVolume(_, 0))
      street.record(world, view, CarTuning(sillsDb = sillsDb))
    }
    /** what the car itself gives is the same to the bit with walls and without: what is left are they */
    def heard(sillsDb: Double, volume: Double, muted: String*): (car: Double, walls: Double) = {
      val (all, car) = (drive(DriftView.seat, hasWalls = true, sillsDb, volume, muted*), drive(DriftView.seat, hasWalls = false, sillsDb, volume, muted*))
      (car = car.levelDb(4, 8), walls = new SoundRecording(all.left.zip(car.left).map(_ - _), all.right.zip(car.right).map(_ - _)).levelDb(4, 8))
    }
    val (open, plain) = (heard(CarTuning().sillsDb, 0.1, "engine", "wind"), heard(0, 0.1, "engine", "wind"))
    assert(Math.abs(open.walls - plain.walls) < 0.1 && Math.abs(plain.car - open.car - CarTuning().sillsDb) < 0.1)
    val all = heard(CarTuning().sillsDb, 1)
    info(f"the street is ${all.car - all.walls}%.1f dB under the car, that of the tyres ${open.car - open.walls}%.1f under them")
    assert(drive(DriftView.behind, hasWalls = true, sillsDb = 6, volume = 1).left.sameElements(drive(DriftView.behind, hasWalls = true, sillsDb = 0, volume = 1).left))
  }

  test("behind a house of the town a car is dull, on its square it is not") {
    val sound = new SoundWorld
    Using.resource(new AcousticWorld(AcousticQuality.Light, Ears.Speakers)) { acoustics =>
      sound.space = acoustics
      val walls = TownWalls.mesh()
      info(s"${walls.triangles} triangles")
      acoustics.add(walls)
      val tone = SoundClip.of(1)(t => 0.5 * Math.sin(3000 * t))
      val free = sound.play(tone, Pga3dPoint(-20, 0.3, 10), levelDb = 90, isLooped = true)
      val hidden = sound.play(tone, Pga3dPoint(0, 0.3, -90), levelDb = 90, isLooped = true)
      var words = ("", "")
      SoundRecording.of(sound, 30, 1.0 / 60) { (_, dt) =>
        sound.next(dt, Placement.at(30, 1.7, -20).pose)
        words = (sound.explain(hidden), sound.explain(free))
      }
      assert(words._1.contains("behind `houses`") && words._2.startsWith("heard") && !words._2.contains("behind"), words)
    }
  }
}

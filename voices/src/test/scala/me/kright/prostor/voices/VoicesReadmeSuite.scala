package me.kright.prostor.voices

import me.kright.gametools.pga3d.*
import me.kright.prostor.sound.{SoundRecording, SoundWorld}
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

/** The examples of `voices/README.md`. */
class VoicesReadmeSuite extends AnyFunSuite {
  private def ahead(metres: Double): Pga3dMotor = Pga3dTranslator.addVector(Pga3dVector(0, 0, metres)).toMotor

  test("the car of the README drives by, and is heard with its engine in each gear") {
    val sound = new SoundWorld
    val car = new CarSources(sound, EngineSound.six)
    val pedal = 1.0
    val seen = ArraySeq.newBuilder[Double]
    val heard = SoundRecording.of(sound, frames = 240, dt = 1.0 / 60) { (frame, dt) =>
      val speed = 0.15 * frame
      val pose = ahead(3)

      car.engine.rpm = 1000 + 5500 * (speed / 14 % 1)
      car.engine.throttle = pedal
      car.engine.load = pedal
      for (tyre <- car.tyres) tyre.rolling = speed
      car.gears.gear = 1 + (speed / 14).toInt
      car.gears.rpm = speed * 120
      car.gears.load = pedal
      car.follow(pose)

      seen += car.engine.rpm
      sound.next(dt, Pga3dMotor.id)
    }
    assert(seen.result().max > 6400 && seen.result().count(_ < 1200) > 5)
    assert(heard.levelDb(1, 4) > -30 && heard.peak < 1)
  }

  test("an engine of the README's own numbers is taken while it plays, by code and by text") {
    val engine = new EngineVoice
    val mine = EngineSound(
      firings = EngineSound.inOrder(1, 2, 4, 5, 3),
      exhaust = DuctSound.exhaust.copy(levelDb = 104, silencer = 3000),
      idleRpm = 900, limitRpm = 8200)
    engine.sound = mine
    engine.fired(cylinder = 2, share = 0.93)
    assert(engine.sound == mine)

    val car = new CarSources(new SoundWorld)
    val short = GearSound(gears = ArraySeq(GearPair(13, 41), GearPair(19, 37), GearPair(25, 34)), axle = GearPair(9, 41, moreDb = -3))
    car.gears.sound = short
    assert(car.gears.sound == short)

    val louder = mine.withNumber("exhaust.levelDb", 107)
    val kept = louder.text
    engine.sound = EngineSound.eight.changedBy("exhaust.silencer = 1500")
    val told = Array.newBuilder[String]
    def println(line: String): Unit = told += line
    for (number <- mine.numbers) println(s"${number.name} is ${number.value}")
    assert(mine.changedBy(kept) == louder && engine.sound.exhaust.silencer == 1500 && told.result().contains("limitRpm is 8200.0"))
  }

  test("the slip of a game that counts it in shares, a road of its own, and the wind at a head") {
    val shares = TyreSound(slipFrom = 0.8, slipFull = 1.5)
    val wet = RoadSound(hum = 0.7, swish = 2, swishHertz = 900)
    assert(VoiceLab.levelDb(VoiceLab.tyre(shares, rolling = 20, slip = 1.5)) > VoiceLab.levelDb(VoiceLab.tyre(shares, rolling = 20, slip = 0.8)) + 6)
    assert(VoiceLab.levelDb(VoiceLab.tyre(shares, rolling = 20, road = wet)) > VoiceLab.levelDb(VoiceLab.tyre(shares, rolling = 20)))

    val sound = new SoundWorld
    val (airspeed, head) = (40.0, Pga3dMotor.id)
    val wind = new WindVoice(WindSound(levelDb = 75, from = 20, at = 40))
    val ears = new VoiceSources(sound, wind, WindVoice.places(), hasEcho = false)
    val heard = SoundRecording.of(sound, frames = 60, dt = 1.0 / 60) { (_, dt) =>
      wind.speed = airspeed
      ears.follow(head, isCarried = true)
      sound.next(dt, head)
    }
    assert(heard.levelDb(0.5) > -40)
  }
}

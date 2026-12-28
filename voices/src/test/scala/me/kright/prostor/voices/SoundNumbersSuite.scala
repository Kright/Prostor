package me.kright.prostor.voices

import me.kright.prostor.voices.VoiceLab.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class SoundNumbersSuite extends AnyFunSuite {
  test("each number of a sound has a name, by which it is read and changed, and no other changes with it") {
    val names = EngineSound.four.numbers.map(_.name)
    assert(names.distinct == names && names.containsSlice(Seq("firings.0", "firings.1")) && Seq("hum", "exhaust.silencer", "intake.rings.2.hertz", "block.knock").forall(names.contains))
    val changed = EngineSound.four.withNumber("exhaust.rings.1.hertz", 180)
    assert(changed.exhaust.rings(1).hertz == 180)
    assert(changed.numbers.zip(EngineSound.four.numbers).filter(_ != _).map(_._1) == ArraySeq(SoundNumber("exhaust.rings.1.hertz", 180)))
  }

  test("as text all of a sound comes back to the bit, and a part of its lines changes that part") {
    for (sound <- Seq(EngineSound.six, EngineSound.eight)) assert(sound.withNumber("hum", 1.0 / 3).changedBy(sound.withNumber("hum", 1.0 / 3).text) == sound.withNumber("hum", 1.0 / 3))
    assert(TyreSound().changedBy("squealHertz = 700\n\n rollDb=70 ") == TyreSound(squealHertz = 700, rollDb = 70))
    assert(EngineSound.four.copy(intake = DuctSound.none).text.contains("intake.levelDb = -Infinity"))
  }

  test("a name that is not there, a value that cannot be and a line that is none are refused by words") {
    assert(intercept[IllegalArgumentException](WindSound().withNumber("hertzz", 1)).getMessage.contains("hertz, "))
    intercept[IllegalArgumentException](EngineSound.four.withNumber("exhaust.rings.9.hertz", 100))
    intercept[IllegalArgumentException](EngineSound.four.withNumber("exhaust", 100))
    intercept[IllegalArgumentException](EngineSound.four.withNumber("attack", -1))
    intercept[IllegalArgumentException](WindSound().changedBy("hertz: 300"))
    intercept[IllegalArgumentException](WindSound().changedBy("hertz = loud"))
  }

  test("whatever a number is made, a sound refuses it or stays finite") {
    val wrong = Seq(Double.NaN, Double.PositiveInfinity, Double.NegativeInfinity, -1.0, 0.0, 1e-300, 0.05, 1.0, 100.0, 1e4, 1e300)
    var (refused, played) = (0, 0)
    def all[T: SoundNumbers](sound: T)(heard: T => Array[Array[Float]]): Unit =
      for (number <- sound.numbers; value <- wrong) {
        val made = try Some(sound.withNumber(number.name, value)) catch { case _: IllegalArgumentException => None }
        if (made.isEmpty) refused += 1
        for (it <- made) {
          played += 1
          assert(heard(it).forall(_.forall(sample => sample.isFinite && Math.abs(sample) < 1e6)), s"${number.name} = $value")
        }
      }

    def short(voice: me.kright.prostor.sound.SoundVoice): Array[Array[Float]] = play(voice, seconds = 0.05)(_ => ())
    for (sound <- Seq(EngineSound.four, EngineSound.diesel); rpm <- Seq(300.0, 30_000.0)) all(sound) { it =>
      val voice = new EngineVoice(it)
      voice.rpm = rpm
      voice.load = 1
      voice.throttle = 1
      short(voice)
    }
    def rolling(tyre: TyreSound, road: RoadSound): Array[Array[Float]] = {
      val voice = new TyreVoice(tyre, seed = 1)
      voice.rolling = 300
      voice.slip = 1000
      voice.road = road
      short(voice)
    }
    all(TyreSound())(rolling(_, RoadSound.gravel))
    all(RoadSound.gravel)(rolling(TyreSound(), _))
    all(WindSound()) { it =>
      val voice = new WindVoice(it)
      voice.speed = 60
      short(voice)
    }
    all(PropellerSound()) { it =>
      val voice = new PropellerVoice(it)
      voice.rpm = 60_000
      voice.load = 1
      short(voice)
    }
    all(GearSound.straight) { it =>
      val voice = new GearVoice(it)
      voice.rpm = 20_000
      voice.load = 1
      voice.gear = 1
      short(voice)
    }
    info(s"$refused refused, $played played")
    assert(refused > 200 && played > 200)
  }
}

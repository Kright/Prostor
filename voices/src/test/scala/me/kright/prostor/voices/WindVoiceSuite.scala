package me.kright.prostor.voices

import me.kright.prostor.voices.VoiceLab.*
import org.scalatest.funsuite.AnyFunSuite

class WindVoiceSuite extends AnyFunSuite {
  private def wind(sound: WindSound, speed: Double): Array[Array[Float]] = {
    val voice = new WindVoice(sound)
    voice.speed = speed
    play(voice, seconds = 4)(_ => ())
  }

  test("it is silent up to `from`, has its level at `at`, and grows by its power") {
    val of = WindSound(levelDb = 77, from = 20, at = 40, power = 3)
    def level(sound: WindSound, speed: Double): Double = levelDb(wind(sound, speed)(0))
    assert(level(of, 20) == Double.NegativeInfinity && Math.abs(level(of, 40) - 77) < 1.5 && Math.abs(level(of, 30) - 77 + 18) < 1.5)
    assert(Math.abs(level(of.copy(power = 2), 60) - level(of, 40) - 12) < 1.5)
    assert(level(of, Double.NaN) == Double.NegativeInfinity && level(of, Double.PositiveInfinity).isFinite)
  }

  test("closed windows take its hiss, a windscreen gives it a rumble, all of it as loud with any shares, and gusts swell it") {
    def over(sound: WindSound, hertz: Double): Double = {
      val samples = wind(sound, 40)(0)
      octaveDb(samples, hertz) - octaveDb(samples, 400)
    }
    val calm = WindSound(buffeting = 0.5, silencer = 3000)
    assert(over(calm.copy(silencer = 600), 2500) < over(calm, 2500) - 10)
    assert(over(calm.copy(buffeting = 2), 60) > over(calm, 60) + 3)
    assert(over(calm.copy(hiss = 10), 2500) > over(calm, 2500) + 3)
    val rush = WindSound(buffeting = 0, hiss = 0)
    assert(over(rush.copy(hertz = 1500), 1500) > over(rush, 1500) + 4)
    for (sound <- Seq(WindSound(), calm, rush, calm.copy(hiss = 3))) assert(Math.abs(levelDb(wind(sound, sound.at)(0)) - sound.levelDb) < 1.5, sound)
    def swells(sound: WindSound): Double = {
      val levels = wind(sound, 40)(0).grouped(4800).map(levelDb).toSeq
      levels.max - levels.min
    }
    assert(swells(WindSound(gusts = 0.6)) > swells(WindSound(gusts = 0)) + 3)
  }

  test("the two ears hear two winds") {
    val Array(left, right) = wind(WindSound(), 40): @unchecked
    val both = left.zip(right).map(_ + _)
    assert(Math.abs(levelDb(both) - levelDb(left) - 3) < 1)
  }

  test("as it is it is the wind of an open car: 13.5 dB louder at twice the speed, its strongest octave under 100 Hz, and falling by 3 dB an octave at least above") {
    val samples = wind(WindSound(), 27.8)(0)
    assert(Math.abs(levelDb(samples) - levelDb(wind(WindSound(), 13.9)(0)) - 13.5) < 1)
    val octaves = Seq(63.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0).map(octaveDb(samples, _))
    info(octaves.map(db => f"$db%.1f").mkString("dB of the octaves from 63 Hz on: ", ", ", ""))
    assert(octaves.head == octaves.max && octaves.drop(1).zip(octaves.drop(2)).forall((low, high) => high < low - 3))
  }
}

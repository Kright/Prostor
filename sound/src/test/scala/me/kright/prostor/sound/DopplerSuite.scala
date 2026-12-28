package me.kright.prostor.sound

import me.kright.gametools.pga3d.*
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

class DopplerSuite extends AnyFunSuite {
  private val c = SoundAir().speed

  /** by when it is heard: a tone of 1000 Hz goes along x at 5 m from the head */
  private def expected(second: Double, speed: Double, begin: Double): Double = {
    def way(sent: Double): Double = Math.hypot(begin + speed * sent, 5)

    var sent = second
    for (_ <- 0 until 100) sent = second - way(sent) / c
    1000 / (1 + speed * (begin + speed * sent) / way(sent) / c)
  }

  for ((speed, rate) <- Seq((30.0, 60), (-30.0, 144), (80.0, 30), (15.0, 60)))
    test(s"a siren that goes by at $speed m/s has the tone of the formula within 0.02 %, at $rate frames a second") {
      val sound = new SoundWorld
      val begin = -speed
      val siren = sound.play(tone(1000), Pga3dPoint(begin, 0, 5), levelDb = 90, isLooped = true)
      val heard = SoundRecording.of(sound, frames = 2 * rate, dt = 1.0 / rate) { (frame, dt) =>
        siren.place = Pga3dPoint(begin + speed * frame * dt, 0, 5)
        sound.next(dt, still)
      }

      for (second <- Seq(0.3, 0.5, 0.7, 1.5, 1.8)) {
        val formula = expected(second, speed, begin)
        info(f"$second%.1f s: ${heard.toneAt(second)}%.2f Hz, formula $formula%.2f")
        assert(Math.abs(heard.toneAt(second) / formula - 1) < 2e-4, second)
      }
    }

  test("a tone of 8 kHz that comes at 30 m/s has no false ones over -55 dB beside it") {
    val sound = new SoundWorld
    val siren = sound.play(tone(8000), Pga3dPoint(0, 0, 60), levelDb = 100, isLooped = true)
    val heard = SoundRecording.of(sound, frames = 90, dt = 1.0 / 60) { (frame, dt) =>
      siren.place = Pga3dPoint(0, 0, 60 - 30.0 * frame * dt)
      sound.next(dt, still)
    }
    val falseDb = Spectrum.falseDb(heard.left, centre = 60_000)
    info(f"the strongest false tone: $falseDb%.0f dB")
    assert(falseDb < -55)
  }

  test("a listener who goes towards a sound hears it higher, by their own formula") {
    val sound = new SoundWorld
    sound.play(tone(1000), Pga3dPoint(0, 0, 100), levelDb = 90, isLooped = true)
    val heard = SoundRecording.of(sound, frames = 90, dt = 1.0 / 60)((frame, dt) => sound.next(dt, Pga3dTranslator.addVector(Pga3dVector(0, 0, 30.0 * frame * dt)).toMotor))

    assert(Math.abs(heard.toneAt(1) / (1000 * (1 + 30 / c)) - 1) < 1e-3)
  }

  test("a sound that begins is heard as late as its way is long") {
    val sound = new SoundWorld
    val heard = SoundRecording.of(sound, frames = 60, dt = 1.0 / 60) { (frame, dt) =>
      if (frame == 0) sound.play(tone(500), Pga3dPoint(0, 0, 100), levelDb = 90)
      sound.next(dt, still)
    }
    val audible = heard.peak * 0.05
    val first = heard.left.indexWhere(Math.abs(_) > audible) / 48000.0
    // the limiter looks 3 ms ahead
    assert(Math.abs(first - 100 / c - 0.003) < 0.0005)
  }
}

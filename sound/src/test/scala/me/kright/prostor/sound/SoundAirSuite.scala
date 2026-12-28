package me.kright.prostor.sound

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.sound.Tones.*
import me.kright.prostor.sound.mixing.{AirTable, StateFilter}
import org.scalatest.funsuite.AnyFunSuite

class SoundAirSuite extends AnyFunSuite {
  test("a kilometre takes what the tables of ISO 9613-1 say") {
    val hertz = Vector(125, 250, 500, 1000, 2000, 4000, 8000)
    val tables = Seq(
      SoundAir(celsius = 20, humidity = 0.7) -> Vector(0.3, 1.1, 2.8, 5.0, 9.0, 22.9, 76.6),
      SoundAir(celsius = 10, humidity = 0.7) -> Vector(0.4, 1.0, 1.9, 3.7, 9.7, 32.8, 117.0),
      SoundAir(celsius = 15, humidity = 0.2) -> Vector(0.6, 1.2, 2.7, 8.2, 28.2, 88.8, 202.0),
      SoundAir(celsius = 30, humidity = 0.7) -> Vector(0.3, 1.0, 3.1, 7.4, 12.7, 23.1, 59.3),
    )
    // a table is rounded to a tenth, and to the middles of octaves that are a little off
    for ((air, losses) <- tables; (tone, loss) <- hertz.zip(losses)) assert(Math.abs(air.lossDb(tone) * 1000 - loss) < 0.06 + 0.015 * loss, s"$air, $tone Hz")
    assert(Math.abs(SoundAir().speed - 343.2) < 0.1)
  }

  test("the low-pass of a way takes what the air does, within 3 dB up to 20 dB") {
    val air = SoundAir()
    val table = new AirTable(air)
    for (metres <- Seq(30, 100, 300); hertz <- Seq(1000, 2000, 4000, 8000, 12000)) {
      val exact = air.lossDb(hertz) * metres
      val filter = new StateFilter
      filter.lowPass(table.lowPass(metres))
      val samples = Array.tabulate(9600)(i => Math.sin(2 * Math.PI * hertz * i / 48000).toFloat)
      filter.process(samples)
      val left = -10 * Math.log10(2 * samples.drop(4800).map(sample => sample.toDouble * sample).sum / 4800)
      info(f"$metres m, $hertz Hz: the air $exact%.1f dB, the filter $left%.1f")
      if (exact < 20) assert(Math.abs(left - exact) < 3)
    }
  }

  test("a sound from afar is dull, a near one is not") {
    def loss(metres: Double): Double = {
      def level(hertz: Double): Double = {
        val sound = new SoundWorld
        sound.play(tone(hertz), Pga3dPoint(0, 0, metres), levelDb = 100, isLooped = true)
        SoundRecording.of(sound, frames = 90, dt = 1.0 / 60)((_, dt) => sound.next(dt, still)).levelDb(1, 1.4)
      }
      level(200) - level(8000)
    }
    assert(loss(5) < 0.3)
    assert(Math.abs(loss(200) - SoundAir().lossDb(8000) * 200) < 3)
  }

  test("sound is slower in the cold") {
    val sound = new SoundWorld
    sound.air = SoundAir(celsius = -20)
    val heard = SoundRecording.of(sound, frames = 60, dt = 1.0 / 60) { (frame, dt) =>
      if (frame == 0) sound.play(tone(500), Pga3dPoint(0, 0, 200), levelDb = 100)
      sound.next(dt, still)
    }
    assert(Math.abs(heard.left.indexWhere(Math.abs(_) > heard.peak * 0.05) / 48000.0 - 200 / 318.9 - 0.003) < 0.001)
  }
}

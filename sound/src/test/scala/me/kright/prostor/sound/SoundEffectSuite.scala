package me.kright.prostor.sound

import me.kright.prostor.sound.Equalizer as BusEqualizer
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

/** by a tone of a tenth of the full output on the bus `flat` */
class SoundEffectSuite extends AnyFunSuite {
  private def levelDb(hertz: Double, gain: Double = 0.2)(effects: SoundEffect*): Double = {
    val sound = new SoundWorld
    sound.playFlat(Tones.tone(hertz), gain = gain, isLooped = true)
    sound.flat.effects = effects.to(ArraySeq)
    SoundRecording.of(sound, frames = 60, dt = 1.0 / 60)((_, dt) => sound.next(dt, Tones.still)).levelDb(0.6, 1)
  }

  private def changeDb(hertz: Double, effect: SoundEffect): Double = levelDb(hertz)(effect) - levelDb(hertz)()

  test("a low-pass takes 3 dB at its frequency and 12 for each octave over it") {
    assert(Math.abs(changeDb(1000, new LowPass(1000)) + 3) < 0.1)
    assert(Math.abs(changeDb(200, new LowPass(1000))) < 0.1)
    assert(Math.abs(changeDb(4000, new LowPass(1000)) + 24) < 1)
  }

  test("an equalizer changes what lies low, high and in a band by its decibels, and nothing else") {
    val bands = ArraySeq(EqualizerBand(hertz = 1000, db = 9))
    val changes = for (hertz <- Seq(20.0, 1000.0, 1000 / Math.sqrt(2), 16_000.0)) yield changeDb(hertz, new BusEqualizer(lowDb = 6, highDb = -6, bands))
    for ((change, expected) <- changes.zip(Seq(6.0, 9.0, 4.5, -6.0))) assert(Math.abs(change - expected) < 0.6, changes)
  }

  test("a compressor leaves a third of what is over its threshold, and nothing changes below it") {
    val compressor = () => new Compressor(fromDb = -30, ratio = 3, byDb = 0)
    val (loud, quiet) = (levelDb(1000, gain = 0.2)(), levelDb(1000, gain = 0.02)())
    assert(Math.abs(levelDb(1000, gain = 0.2)(compressor()) - (-30 + (loud + 30) / 3)) < 0.6)
    assert(quiet < -30 && Math.abs(levelDb(1000, gain = 0.02)(compressor()) - quiet) < 0.1)
  }

  test("volumes of the tree multiply: half on a bus, half on its parent, a quarter by the game") {
    def heard(change: SoundWorld => Unit): Double = {
      val sound = new SoundWorld
      val music = new SoundBus("music", parent = sound.flat)
      sound.playFlat(Tones.tone(500), bus = music, gain = 0.2, isLooped = true)
      change(sound)
      music.gain = if (sound.settings.volumes.isEmpty) 1 else 0.25
      SoundRecording.of(sound, frames = 60, dt = 1.0 / 60)((_, dt) => sound.next(dt, Tones.still)).levelDb(0.5, 1)
    }
    val change = heard(sound => sound.settings = sound.settings.withVolume("music", 0.5).withVolume("flat", 0.5)) - heard(_ => ())
    assert(Math.abs(change - 20 * Math.log10(1.0 / 16)) < 0.01)
  }

  test("settings come back from their text, and what is unknown is passed over") {
    val settings = SoundSettings(heard = 24, device = "Speakers = 2").withVolume("master", 0.5).withVolume("music", 0)
    assert(SoundSettings().changedBy(settings.text) == settings)
    assert(SoundSettings().changedBy("# mine\nloudness = 3\nvolume.master = 0.25\n") == SoundSettings().withVolume("master", 0.25))
    assert(intercept[IllegalArgumentException](SoundSettings().changedBy("heard = many")).getMessage.contains("heard is no number"))
  }
}

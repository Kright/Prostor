package me.kright.prostor.sound

import me.kright.gametools.pga3d.*
import me.kright.prostor.sound.Equalizer as BusEqualizer
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

/** A fade of 20 ms bends a tone of 300 Hz a little more than it bends itself; a step of 0.3 % of its height is above the bound. */
class ClickSuite extends AnyFunSuite {
  private val hertz = 300.0

  private def hum(sound: SoundWorld, place: Pga3dPoint): SoundSource = sound.play(tone(hertz), place, levelDb = 90, isLooped = true)

  private def record(sound: SoundWorld)(frame: Int => Unit): SoundRecording = SoundRecording.of(sound, frames = 90, dt = 1.0 / 60) { (i, _) => frame(i) }

  private def assertSmooth(heard: SoundRecording): Unit = {
    // the first tenth is on its way
    val worst = Math.max(roughness(heard.left, hertz, from = 0.1), roughness(heard.right, hertz, from = 0.1))
    info(f"$worst%.3f of the tone")
    assert(worst < 2.5)
  }

  test("a source that jumps to another place is crossfaded") {
    val sound = new SoundWorld
    val source = hum(sound, Pga3dPoint(5, 0, 5))
    assertSmooth(record(sound) { i =>
      if (i == 40) source.place = Pga3dPoint(-20, 0, 3)
      sound.next(1.0 / 60, still)
    })
  }

  test("a source or a head that is put a few metres aside is no fast motion, and does not chirp") {
    for (metres <- Seq(2.0, 5.0)) {
      val sound = new SoundWorld
      val source = hum(sound, Pga3dPoint(0, 0, 8))
      assertSmooth(record(sound) { i =>
        if (i == 40) source.place = Pga3dPoint(0, 0, 8 - metres)
        sound.next(1.0 / 60, if (i < 60) still else Pga3dTranslator.addVector(Pga3dVector(0, 0, -metres)).toMotor)
      })
    }
  }

  test("a source that jumps in each frame does not click") {
    val sound = new SoundWorld
    val source = hum(sound, Pga3dPoint(5, 0, 5))
    assertSmooth(record(sound) { i =>
      if (i >= 40) source.place = Pga3dPoint(if (i % 2 == 0) -10 else 10, 0, 5)
      sound.next(1.0 / 60, still)
    })
  }

  test("another view is a cut, and tones neither click nor bend") {
    val sound = new SoundWorld
    val source = hum(sound, Pga3dPoint(5, 0, 5))
    val heard = record(sound) { i =>
      source.place = Pga3dPoint(5, 0, 5 + i * 0.2)
      sound.next(1.0 / 60, if (i < 40) still else Pga3dTranslator.addVector(Pga3dVector(300, 0, 0)).toMotor, isCut = i == 40)
    }
    assertSmooth(heard)
    // it comes from far now, and still it is the same tone
    assert(Math.abs(heard.toneAt(0.9) / hertz - 1) < 0.01, heard.toneAt(0.9))
  }

  test("a pause fades what has a place and comes back without a click, and music plays on") {
    val sound = new SoundWorld
    hum(sound, Pga3dPoint(5, 0, 5))
    val heard = record(sound)(i => sound.next(if (i >= 30 && i < 60) 0 else 1.0 / 60, still))

    assertSmooth(heard)
    assert(heard.levelDb(0.55, 0.98) == Double.NegativeInfinity)
    assert(Math.abs(heard.levelDb(0.3, 0.45) - heard.levelDb(1.1, 1.4)) < 0.1)

    val music = new SoundWorld
    music.playFlat(tone(hertz), isLooped = true)
    val flat = record(music)(i => music.next(if (i >= 30 && i < 60) 0 else 1.0 / 60, still))
    assertSmooth(flat)
    assert(Math.abs(flat.levelDb(0.3, 0.45) - flat.levelDb(0.6, 0.9)) < 0.01)
  }

  test("a loop that stands still is waited for 200 ms, then what has a place fades until it goes on") {
    val sound = new SoundWorld
    hum(sound, Pga3dPoint(5, 0, 5))
    val heard = record(sound)(i => if (i < 30 || i > 60) sound.next(1.0 / 60, still))

    assertSmooth(heard)
    assert(heard.levelDb(0.55, 0.65) > heard.levelDb(0.2, 0.3) - 0.1)
    assert(heard.levelDb(0.75, 0.95) == Double.NegativeInfinity)
    assert(heard.levelDb(1.2, 1.4) > heard.levelDb(0.2, 0.3) - 0.1)
  }

  test("stop fades, a volume glides, and a source that comes in the middle of its sound rises") {
    val sound = new SoundWorld
    val source = hum(sound, Pga3dPoint(5, 0, 5))
    assertSmooth(record(sound) { i =>
      if (i == 30) sound.settings = sound.settings.withVolume("outside", 0.1)
      if (i == 45) sound.settings = SoundSettings()
      if (i == 60) source.stop()
      sound.next(1.0 / 60, still)
    })
    assert(source.hasEnded)
  }

  test("a source that joins a voice in the middle of its sound begins softly") {
    for (metres <- Seq(2.0, 30.0)) {
      val sound = new SoundWorld
      val voice = new HummingVoice(outputs = 2)
      sound.add(new SoundSource(voice, Pga3dPoint(5, 0, metres), levelDb = 90))
      assertSmooth(record(sound) { i =>
        if (i == 45) sound.add(new SoundSource(voice, Pga3dPoint(5, 0, metres), levelDb = 90, output = 1))
        sound.next(1.0 / 60, still)
      })
    }
  }

  test("who gets into a car hears its sound without a click, near and far") {
    for (metres <- Seq(1.0, 4.0, 25.0)) {
      val sound = new SoundWorld
      val source = hum(sound, Pga3dPoint(0, 0, metres))
      assertSmooth(record(sound) { i =>
        source.isCarried = i >= 40 && i < 60
        sound.next(1.0 / 60, still)
      })
    }
  }

  test("effects come and go without a click, and one that stays goes on as it was") {
    val sound = new SoundWorld
    hum(sound, Pga3dPoint(5, 0, 5))
    val muffled = new LowPass(200)
    val other = new BusEqualizer(lowDb = 6)
    val heard = record(sound) { i =>
      if (i == 20) sound.outside.effects = ArraySeq(muffled)
      if (i == 35) sound.outside.effects = ArraySeq(other, muffled)
      if (i == 50) sound.outside.effects = ArraySeq(other)
      if (i == 65) sound.outside.effects = ArraySeq.empty
      sound.next(1.0 / 60, still)
    }
    assertSmooth(heard)
    assert(heard.levelDb(0.45, 0.55) < heard.levelDb(0.2, 0.3) - 6)
    assert(Math.abs(heard.levelDb(1.3, 1.45) - heard.levelDb(0.2, 0.3)) < 0.01)
  }

  test("a head that turns once a second hears no step") {
    val sound = new SoundWorld
    hum(sound, Pga3dPoint(5, 0, 5))
    assertSmooth(record(sound)(i => sound.next(1.0 / 60, turned(2 * Math.PI * i / 60))))
  }
}

package me.kright.prostor.sound

import me.kright.gametools.pga3d.*
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

/** What a space gets and gives beyond single sounds. */
class SpaceAnswerSuite extends AnyFunSuite {
  private val dt = 1.0 / 60

  test("a space is asked for what its place answers in each block, with nothing heard too, and it fades in a pause") {
    val sound = new SoundWorld
    val space = new HummingSpace
    sound.space = space
    val head = Pga3dTranslator.addVector(Pga3dVector(1, 2, 3)).toMotor
    val heard = SoundRecording.of(sound, 120, dt)((i, _) => sound.next(if (i < 60) dt else 0, head, isCut = i == 30))
    assert(heard.levelDb(0.3, 0.9) > -5 && heard.levelDb(1.3, 1.9) < -150)
    val (beginning, cut) = (1, 1)
    assert((space.place - Pga3dPoint(1, 2, 3)).norm < 1e-9 && space.cuts == beginning + cut && space.asked > 180)
  }

  test("a space that fails as it answers is left out, and the report says why") {
    val sound = new SoundWorld
    val space = new HummingSpace(isFailing = true)
    sound.space = space
    sound.play(tone(500), Pga3dPoint(0, 0, 5), levelDb = 95, isLooped = true)
    var report = ""
    val heard = SoundRecording.of(sound, 60, dt) { (i, _) =>
      sound.next(dt, still)
      if (i == 40) report = sound.report
    }
    assert(space.asked < 5 && report.contains("no walls") && heard.levelDb(0.5, 1) > -40)
  }

  test("a space is told the place in the world and the gain of the buses, and what it says of walls is explained and forgotten by who sounds for two speakers") {
    val sound = new SoundWorld
    val space = new HummingSpace
    sound.space = space
    val cars = new SoundBus("cars", sound.outside)
    cars.gain = 0.5
    val source = sound.play(tone(500), Pga3dPoint(0, 0, 5), levelDb = 95, isLooped = true, bus = cars)
    SoundRecording.of(sound, 60, dt) { (i, _) =>
      sound.next(dt, still)
      if (i == 40) assert(sound.explain(source).contains("-10.0 behind `a hill`"), sound.explain(source))
      if (i == 41) sound.space = TwoSpeakers
      if (i == 59) assert(source.passing == 1 && !sound.explain(source).contains("behind"), sound.explain(source))
    }
    assert(Math.abs(space.busGain - 0.5) < 1e-6 && (space.heardAt - Pga3dPoint(0, 0, 5)).norm < 1e-9)
  }
}

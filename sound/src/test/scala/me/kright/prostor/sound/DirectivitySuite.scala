package me.kright.prostor.sound

import me.kright.gametools.pga3d.*
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

class DirectivitySuite extends AnyFunSuite {
  private val sides = Directivity(lowDb = -2, highDb = -12, hertz = 1000)
  private val dt = 1.0 / 60

  /** @param turn of the loud side from the way to who listens, in radians, by the frame */
  private def heard(hertz: Double, directivity: Directivity, frames: Int = 60, isCarried: Boolean = false, head: Pga3dMotor = still)(turn: Int => Double): SoundRecording = {
    val sound = new SoundWorld
    val source = sound.play(tone(hertz), Pga3dPoint(0, 0, 5), levelDb = 90, isLooped = true)
    source.directivity = directivity
    source.isCarried = isCarried
    SoundRecording.of(sound, frames, dt) { (frame, dt) =>
      source.ahead = Pga3dVector(3 * Math.sin(turn(frame)), 0, -3 * Math.cos(turn(frame)))
      sound.next(dt, head)
    }
  }

  test("ahead of it a thing is as loud as without a side, behind it as much softer as told, highs more than lows, and beside it by half") {
    for ((hertz, db) <- Seq((60.0, -2.0), (12_000.0, -12.0)); isCarried <- Seq(false, true)) {
      val plain = heard(hertz, Directivity.none, isCarried = isCarried)(_ => 0).levelDb(0.5)
      for ((turn, share) <- Seq((0.0, 0.0), (Math.PI / 2, 0.5), (Math.PI / 3, 0.25), (Math.PI, 1.0))) {
        val taken = heard(hertz, sides, isCarried = isCarried)(_ => turn).levelDb(0.5) - plain
        assert(Math.abs(taken - share * db) < 0.2, s"$hertz Hz at $turn")
      }
    }
  }

  test("a thing without a side sounds to the bit as if nobody had told one, and so does one whose side is no number") {
    val plain = heard(500, Directivity.none)(_ => 0)
    assert(heard(500, Directivity.none)(_ => 2).left.sameElements(plain.left))
    val (strange, ahead) = (heard(500, sides)(_ => Double.NaN), heard(500, sides)(_ => 0))
    assert(strange.left.sameElements(ahead.left) && ahead.peak > 0.001)
  }

  test("a head that turns changes nothing of it") {
    def power(head: Pga3dMotor): Double = {
      val recording = heard(12_000, sides, head = head)(_ => 1)
      (recording.left.drop(24_000) ++ recording.right.drop(24_000)).map(sample => sample.toDouble * sample).sum
    }
    assert(Math.abs(power(still) / power(turned(2)) - 1) < 0.06)
  }

  test("it does not click while the thing spins, and when it faces about at once") {
    val hertz = 700.0
    for ((name, turn) <- Seq[(String, Int => Double)](("spins", frame => 0.2 * frame), ("faces about", frame => if (frame / 15 % 2 == 0) 0 else Math.PI))) {
      val rough = roughness(heard(hertz, Directivity(-6, -20), frames = 90)(turn).left, hertz, from = 0.2, to = 1.4)
      info(f"$name: $rough%.2f")
      assert(rough < 1.3)
    }
  }

  test("the loud side goes by with the thing: a siren that comes is brighter than one that goes, and its tone is that of any other") {
    def goes(directivity: Directivity) = {
      val sound = new SoundWorld
      val siren = sound.play(tone(6000), Pga3dPoint(-30, 0, 5), levelDb = 90, isLooped = true)
      siren.directivity = directivity
      siren.ahead = Pga3dVector(1, 0, 0)
      SoundRecording.of(sound, frames = 120, dt) { (frame, dt) =>
        siren.place = Pga3dPoint(-30 + 0.5 * frame, 0, 5)
        sound.next(dt, still)
      }
    }
    val (plain, sided) = (goes(Directivity.none), goes(sides))
    assert(Math.abs(sided.levelDb(0.2, 0.3) - plain.levelDb(0.2, 0.3)) < 0.5)
    assert(sided.levelDb(1.8, 1.9) < plain.levelDb(1.8, 1.9) - 9)
    for (second <- Seq(0.3, 1.8)) assert(Math.abs(sided.toneAt(second) / plain.toneAt(second) - 1) < 2e-4)
  }

  test("the choice of who is heard counts it, and explain tells it") {
    val sound = new SoundWorld
    sound.settings = SoundSettings(heard = 16)
    val away = sound.play(tone(500), Pga3dPoint(0, 0, 10), levelDb = 84, isLooped = true)
    away.directivity = Directivity(-20, -30)
    for (_ <- 0 until 16) sound.play(tone(500), Pga3dPoint(0, 0, 10), levelDb = 80, isLooped = true)
    away.ahead = Pga3dVector(0, 0, 1)
    SoundRecording.of(sound, frames = 90, dt) { (frame, dt) =>
      if (frame == 45) away.ahead = Pga3dVector(0, 0, -1)
      sound.next(dt, still)
      if (frame == 40) assert(sound.explain(away).startsWith("not heard: 17. of 16") && sound.explain(away).contains("-20.0 by the side it is heard from"), sound.explain(away))
      if (frame == 80) assert(sound.explain(away).startsWith("heard: 64 dB"), sound.explain(away))
    }
  }

  test("what goes to all sides is the mean of the power over a ball") {
    val steps = 100_000
    for (db <- Seq(-0.5, -3.0, -12.0, -60.0)) {
      val sum = Iterator.tabulate(steps)(i => Math.pow(10, db * (i + 0.5) / steps / 10)).sum / steps
      assert(Math.abs(Directivity(db, db).lowAround / Math.sqrt(sum) - 1) < 1e-4)
    }
    assert(Directivity.none.highAround == 1)
    for (wrong <- Seq(() => Directivity(1, 0), () => Directivity(0, Double.NaN), () => Directivity(0, 0, hertz = 0))) assertThrows[IllegalArgumentException](wrong())
  }
}

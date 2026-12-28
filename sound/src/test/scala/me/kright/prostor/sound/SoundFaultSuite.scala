package me.kright.prostor.sound

import me.kright.gametools.pga3d.*
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files

/** What a game does wrong stays where it was done. */
class SoundFaultSuite extends AnyFunSuite {
  private val dt = 1.0 / 60

  private def record(sound: SoundWorld, frames: Int = 90)(frame: Int => Unit): SoundRecording = SoundRecording.of(sound, frames, dt)((i, _) => frame(i))

  test("a gain that is nan for a frame is silence for that time, of that bus and of that sound alone") {
    val sound = new SoundWorld
    val music = new SoundBus("music", parent = sound.flat)
    val source = sound.play(tone(300), Pga3dPoint(0, 0, 5), levelDb = 90, isLooped = true)
    val track = sound.playFlat(tone(500), music, gain = 0.1, isLooped = true)
    val heard = record(sound) { i =>
      for (bus <- Seq(sound.outside, music)) bus.gain = if (i == 30) Double.NaN else 1
      track.gain = if (i == 35) Double.NaN else 0.1
      source.gain = if (i == 40) Double.NaN else 1
      sound.next(dt, still)
      if (i == 30) assert(sound.explain(source) == "not heard: the bus outside is silent")
      if (i == 40) assert(sound.explain(source) == "not heard: its gain is NaN")
    }
    assert(heard.left.forall(_.isFinite) && Math.abs(heard.levelDb(0.3, 0.45) - heard.levelDb(1, 1.4)) < 0.01)
  }

  test("a space that makes nan is told and two speakers are there in its place") {
    val sound = new SoundWorld
    sound.play(tone(300), Pga3dPoint(0, 0, 5), levelDb = 90, isLooped = true)
    sound.space = heard => heard.left(3) = Float.NaN
    val heard = record(sound) { i =>
      sound.next(dt, still)
      if (i == 50) assert(sound.report.contains("the space has failed: it has made what is no number"))
    }
    assert(heard.left.forall(_.isFinite) && heard.levelDb(0.3, 0.9) > -36)
  }

  test("a voice that sounds again after a fault is explained as heard, and the report remembers it") {
    val voice = new CountingVoice
    val sound = new SoundWorld
    val source = sound.add(new SoundSource(voice, Pga3dPoint(0, 0, 1), levelDb = 80))
    record(sound, frames = 100) { i =>
      voice.isBroken = i > 5 && i < 9
      sound.next(dt, still)
      if (i == 30) assert(sound.explain(source).contains("its voice fails"))
      if (i == 99) assert(sound.explain(source).startsWith("heard: ") && sound.report.contains("CountingVoice has failed"))
    }
  }

  test("a voice of another world and a source added twice are refused") {
    val (one, two) = (new SoundWorld, new SoundWorld)
    val voice = new HummingVoice
    val source = one.add(new SoundSource(voice, Pga3dPoint(0, 0, 5), levelDb = 90))
    assert(intercept[IllegalArgumentException](two.add(new SoundSource(voice, Pga3dPoint(0, 0, 5), levelDb = 90))).getMessage.nn.contains("a voice sounds in one world"))
    assert(intercept[IllegalArgumentException](one.add(source)).getMessage.nn.contains("has not been added yet"))
    assert(two.explain(source) == "not heard: it is not in this world, SoundWorld.add")

    source.stop()
    one.next(dt, still)
    two.add(new SoundSource(voice, Pga3dPoint(0, 0, 5), levelDb = 90))
    assert(record(two)(_ => two.next(dt, still)).levelDb(0.3, 0.9) > -40)
  }

  test("a voice gets a row of its own length after a longer one had the slot") {
    val sound = new SoundWorld
    val long = sound.add(new SoundSource(new HummingVoice(controls = 5), Pga3dPoint(0, 0, 5), levelDb = 90))
    val short = new HummingVoice(controls = 1)
    record(sound) { i =>
      if (i == 10) long.stop()
      if (i == 30) sound.add(new SoundSource(short, Pga3dPoint(0, 0, 5), levelDb = 90))
      sound.next(dt, still)
    }
    assert(short.rowLength == 1)
  }

  test("samples that are no numbers are refused in a clip") {
    assert(intercept[IllegalArgumentException](SoundClip.of(0.1)(t => Math.log(t - 0.05))).getMessage.nn.contains("samples that are numbers"))
  }

  test("a stream that has ended is forgotten") {
    val file = Files.createTempFile("prostor", ".wav").nn
    val made = tone(500, seconds = 0.2)
    new SoundRecording(made.left, made.right).writeWav(file)
    val sound = new SoundWorld
    val track = sound.playFlat(SoundStream.open(file))
    Files.delete(file)
    record(sound)(_ => sound.next(dt, still))
    assert(track.hasEnded && sound.streams.isEmpty)
  }
}

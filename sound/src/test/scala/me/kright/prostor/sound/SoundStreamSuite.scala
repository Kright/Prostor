package me.kright.prostor.sound

import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Using

class SoundStreamSuite extends AnyFunSuite {
  private val dt = 1.0 / 60

  private def heard(sound: SoundWorld, frames: Int)(frame: Int => Unit = _ => ()): SoundRecording = SoundRecording.of(sound, frames, dt) { (i, dt) =>
    frame(i)
    sound.next(dt, still)
  }

  /** in the time of the clock, by a card that nobody hears */
  private def played(sound: SoundWorld, seconds: Double): SoundRecording = Using.resource(new SoundDevice(sound, keepSeconds = 5, driver = "dummy")) { device =>
    val end = System.nanoTime() + (seconds * 1e9).toLong
    while (System.nanoTime() < end) {
      sound.next(dt, still)
      Thread.sleep(16)
    }
    device.last
  }

  test("what a decoder of a program gives is heard at its rate, left and right, and it is closed once at its end") {
    for (rate <- Seq(8000, 44100, 48000)) {
      val decoder = new ToneDecoder(rate)
      val sound = new SoundWorld
      val track = sound.playFlat(new SoundStream(decoder))
      val recording = heard(sound, frames = 60)()
      val (left, right) = (new SoundRecording(recording.left, recording.left), new SoundRecording(recording.right, recording.right))
      assert(Math.abs(left.toneAt(0.25) - 440) < 0.2 && Math.abs(right.toneAt(0.25) - 660) < 0.2, rate)
      assert(recording.levelDb(0.1, 0.4) > -12.1 && recording.levelDb(0.55, 0.9) == Double.NegativeInfinity)
      assert(track.hasEnded && decoder.closes == 1 && decoder.readsAfterClose == 0 && decoder.rewinds == 0)
    }
  }

  test("a decoder of one channel is heard on both sides, and one that is looped is rewound without a seam and closed when it is stopped") {
    val decoder = new ToneDecoder(channels = 1)
    val sound = new SoundWorld
    val track = sound.playFlat(new SoundStream(decoder), isLooped = true)
    val recording = heard(sound, frames = 180)(frame => if (frame == 150) track.stop())
    assert(recording.left.sameElements(recording.right))
    // 220 waves fit into the half second
    assert(roughness(recording.left, 440, from = 0.05, to = 2.4) < 1.1)
    assert(recording.levelDb(2, 2.4) > -12.1 && recording.levelDb(2.6, 2.9) == Double.NegativeInfinity)
    assert(decoder.rewinds >= 5 && track.hasEnded && decoder.closes == 1 && decoder.readsAfterClose == 0)
  }

  test("a decoder that throws ends its own sound and no other, and says why") {
    val sound = new SoundWorld
    val (broken, whole) = (new ToneDecoder(seconds = 60, failsAt = 2), new ToneDecoder(seconds = 60))
    val stream = new SoundStream(broken)
    val tracks = Seq(stream, new SoundStream(whole)).map(sound.playFlat(_))
    val recording = played(sound, seconds = 3)
    assert(tracks(0).hasEnded && broken.closes == 1 && stream.fault.nn.getMessage == "the disc is scratched")
    assert(!tracks(1).hasEnded && whole.closes == 0 && recording.levelDb(recording.seconds - 0.4, recording.seconds - 0.1) > -13)
    // all but the first of it is read beside the loop
    assert(whole.threads.contains("sound files"))
  }

  test("a decoder that sleeps for longer than the store lasts is silent meanwhile and then goes on") {
    val sound = new SoundWorld
    val decoder = new ToneDecoder(seconds = 60)
    val track = sound.playFlat(new SoundStream(decoder))
    decoder.sleep = 700
    // so much less than the 0.2 s that are read at once
    val recording = played(sound, seconds = 2)
    assert(recording.levelDb(0.35, 0.6) == Double.NegativeInfinity && recording.levelDb(1.2, 1.7) > -12.2 && !track.hasEnded)
  }

  test("a stream that is stopped where nobody mixes is closed too") {
    val sound = new SoundWorld
    val decoder = new ToneDecoder(seconds = 60)
    val track = sound.playFlat(new SoundStream(decoder))
    played(sound, seconds = 0.2)
    assert(decoder.closes == 0)
    track.stop()
    sound.next(dt, still)
    assert(track.hasEnded && decoder.closes == 1 && sound.streams.isEmpty)
  }

  test("a decoder that cannot be is refused, one that counts wrong fails, and what is no number is silence") {
    assert(intercept[IllegalArgumentException](new SoundStream(new ToneDecoder(channels = 6))).getMessage == "ToneDecoder has 6 channels; there may be one or two")
    assert(intercept[IllegalArgumentException](new SoundStream(new ToneDecoder(rate = 100))).getMessage.nn.startsWith("ToneDecoder has 100 samples a second"))

    def of(count: Int, value: Float) = new SoundDecoder {
      val (rate, channels) = (48000, 2)
      def read(samples: Array[Float]): Int = {
        java.util.Arrays.fill(samples, value)
        count
      }
      def rewind(): Unit = ()
    }
    val wrong = new SoundStream(of(count = 100_000, value = 0))
    val nan = new SoundStream(of(count = 100, value = Float.NaN))
    val sound = new SoundWorld
    val tracks = Seq(wrong, nan).map(sound.playFlat(_))
    val recording = heard(sound, frames = 30)()
    assert(tracks(0).hasEnded && wrong.fault.nn.getMessage.nn.startsWith("it says that it has read 100000 samples"))
    assert(!tracks(1).hasEnded && nan.fault == null && recording.peak == 0)
  }
}

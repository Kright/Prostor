package me.kright.prostor.sound

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

/** By samples: what was held is compared with the same sound that was not. A fade of 21 ms that turns about bends a tone of 440 Hz 1.59 times as much as it bends itself, one of 5 ms 2.2 times. */
class HeldSoundSuite extends AnyFunSuite {
  private val dt = 1.0 / 60
  /** in samples: of a fade, and of what the limiter keeps */
  private val fade = 5 * SoundBlock.frames

  private val kinds = Seq[(name: String, make: () => SoundClip | SoundStream)](
    ("a clip", () => tone(441.3, seconds = 5)),
    ("a stream of 48 kHz", () => new SoundStream(new ToneDecoder(rate = 48000, seconds = 5))),
    ("a stream of 44.1 kHz", () => new SoundStream(new ToneDecoder(seconds = 5))),
  )

  private def record(sound: SoundWorld, frames: Int)(frame: Int => Unit): SoundRecording = SoundRecording.of(sound, frames, dt) { (i, dt) =>
    frame(i)
    sound.next(dt, still)
  }

  private def samples(seconds: Double): Int = Math.round(seconds * SoundBlock.rate).toInt

  private def at(frame: Int): Int = samples(frame * dt)

  for (kind <- kinds) {
    test(s"${kind.name} that is held fades, stands, and goes on from the same sample") {
      val whole = record({ val sound = new SoundWorld; sound.playFlat(kind.make()); sound }, frames = 150)(_ => ())
      val sound = new SoundWorld
      val track = sound.playFlat(kind.make())
      val heard = record(sound, frames = 180)(i => track.isHeld = i >= 60 && i < 120)
      val stood = heard.left.length - samples(track.heardSeconds)

      // a second but for the four blocks of the fade
      assert(stood % SoundBlock.frames == 0 && Math.abs(stood - (SoundBlock.rate - 4 * SoundBlock.frames)) <= SoundBlock.frames)
      assert(heard.left.take(at(60)).sameElements(whole.left.take(at(60))))
      assert(heard.left.slice(at(60) + 2 * SoundBlock.frames + fade, at(120)).forall(_ == 0))
      val after = at(120) + SoundBlock.frames + fade
      assert(heard.left.drop(after).sameElements(whole.left.slice(after - stood, heard.left.length - stood)))
      assert(heard.right.drop(after).sameElements(whole.right.slice(after - stood, heard.right.length - stood)))
    }

    test(s"${kind.name} that is held and let go in any haste neither clicks nor jumps") {
      val sound = new SoundWorld
      val track = sound.playFlat(kind.make())
      val heard = record(sound, frames = 240)(i => track.isHeld = if (i < 100) i % 2 == 1 else if (i < 200) i % 7 < 3 else false)
      val worst = roughness(heard.left, 440, from = 0.05)
      info(f"$worst%.3f of the tone")
      assert(worst < 1.7)
      assert(heard.levelDb(3.5, 3.9) > -13)
    }
  }

  test("a decoder is read no further than the store of its stream while that is held") {
    for (isLooped <- Seq(false, true)) {
      val decoder = new ToneDecoder(rate = 48000, seconds = 20)
      val sound = new SoundWorld
      val track = sound.playFlat(new SoundStream(decoder), isLooped = isLooped)
      val read = new Array[Int](600)
      record(sound, frames = 600) { i =>
        track.isHeld = i >= 30 && i < 590
        read(i) = decoder.next
      }
      assert(read(60) == read(589) && read(589) <= samples(track.heardSeconds) + (1 << 16) + 2048)
    }
  }

  test("a held sound that is stopped ends unheard, and its decoder is closed once") {
    val sound = new SoundWorld
    val decoder = new ToneDecoder(seconds = 20)
    val tracks = Seq(sound.playFlat(new SoundStream(decoder)), sound.playFlat(tone(300), isLooped = true))
    val heard = record(sound, frames = 90) { i =>
      if (i == 30) tracks.foreach(_.isHeld = true)
      if (i == 60) tracks.foreach(_.stop())
      if (i == 59) assert(!tracks.exists(_.hasEnded) && decoder.closes == 0)
    }
    assert(heard.levelDb(0.6, 1.5) == Double.NegativeInfinity)
    assert(tracks.forall(_.hasEnded) && decoder.closes == 1 && decoder.readsAfterClose == 0 && sound.streams.isEmpty)
  }

  test("one that begins held is silent, and then heard from its first sample without a fade") {
    for (kind <- kinds) {
      val whole = record({ val sound = new SoundWorld; sound.playFlat(kind.make()); sound }, frames = 60)(_ => ())
      val sound = new SoundWorld
      val track = sound.playFlat(kind.make())
      val heard = record(sound, frames = 60) { i =>
        track.isHeld = i < 30
        if (i == 29) assert(track.heardSeconds == 0)
      }
      val stood = heard.left.length - samples(track.heardSeconds)
      assert(heard.left.take(stood).forall(_ == 0) && heard.left.drop(stood).sameElements(whole.left.take(heard.left.length - stood)), kind.name)
    }
  }

  test("a pause of the world and a held sound do not touch each other") {
    val sound = new SoundWorld
    val bell = sound.play(tone(3000), Pga3dPoint(0, 0, 1), levelDb = 90, isLooped = true)
    val (held, other) = (sound.playFlat(tone(300), gain = 0.5, isLooped = true), sound.playFlat(tone(900), gain = 0.5, isLooped = true))
    val heard = SoundRecording.of(sound, frames = 240, dt) { (i, dt) =>
      // the world stands from 1 to 2 s
      if (i == 90) held.isHeld = true
      if (i == 180) held.isHeld = false
      sound.next(if (i >= 60 && i < 120) 0 else dt, still)
    }
    def hears(hertz: Double, from: Double): Boolean = heard.bandDb(hertz * 0.9, hertz * 1.1, from, from + 0.35) > -60
    val times = Seq(0.5, 1.1, 1.6, 2.1, 3.1)
    assert(times.map(hears(300, _)) == Seq(true, true, false, false, true))
    assert(times.map(hears(900, _)) == Seq(true, true, true, true, true))
    assert(times.map(hears(3000, _)) == Seq(true, false, false, true, true) && !bell.hasEnded)
  }

  test("seconds heard are those of the samples, and of what is looped those within the piece, at any rate") {
    val clip = tone(300, seconds = 0.3)
    val sounds = Seq[(sound: SoundClip | SoundStream, isLooped: Boolean, seconds: Double)]((clip, false, 0.3), (clip, true, 0.3)) ++
      (for (rate <- Seq(8000, 44100, 48000, 96000); isLooped <- Seq(false, true)) yield (new SoundStream(new ToneDecoder(rate)), isLooped, 0.5))
    for (one <- sounds) {
      val sound = new SoundWorld
      val track = sound.playFlat(one.sound, isLooped = one.isLooped)
      val told = new Array[Double](200)
      record(sound, told.length)(i => told(i) = track.heardSeconds)
      for (i <- told.indices) {
        val blocks = Math.ceil(i * dt / SoundBlock.seconds - 1e-6)
        val all = blocks * SoundBlock.seconds
        val right = if (one.isLooped) all % one.seconds else Math.min(all, one.seconds)
        // where it comes round both 0 and its length are right
        val off = Math.abs(told(i) - right)
        assert(Math.min(off, if (one.isLooped) one.seconds - off else off) < 1e-3, s"${one.sound}, looped: ${one.isLooped}, frame $i: ${told(i)}")
        assert(told(i) <= one.seconds + 1e-3)
      }
    }
  }

  test("a held sound stands while nobody mixes, and with another mixer it rises from where it was") {
    val sound = new SoundWorld
    val track = sound.playFlat(tone(300, seconds = 3))
    record(sound, frames = 60)(i => track.isHeld = i >= 30)
    val heard = track.heardSeconds
    assert(Math.abs(heard - 0.52) < 0.01)
    for (_ <- 0 until 300) sound.next(dt, still)
    assert(track.heardSeconds == heard && !track.hasEnded)
    val later = record(sound, frames = 90)(i => if (i == 30) track.isHeld = false)
    assert(later.levelDb(0, 0.45) == Double.NegativeInfinity && roughness(later.left, 300, to = 1.4) < 2.5)
    assert(Math.abs(track.heardSeconds - heard - 1) < 0.01)
  }
}

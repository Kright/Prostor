package me.kright.prostor.sound

import me.kright.gametools.pga3d.*
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class SoundWorldSuite extends AnyFunSuite {
  private val dt = 1.0 / 60

  private def record(sound: SoundWorld, frames: Int = 60)(frame: Int => Unit): SoundRecording = SoundRecording.of(sound, frames, dt)((i, _) => frame(i))

  test("a tone is as loud as its decibels, its distance and the full output say") {
    val sound = new SoundWorld
    sound.play(tone(500), Pga3dPoint(0, 0, 10), levelDb = 95, isLooped = true)
    val heard = record(sound)(_ => sound.next(dt, still))

    // 20 dB for 10 m; a full output is -3 dB by its mean square, and two ears share the power
    assert(Math.abs(heard.levelDb(0.5, 1) - (95 - 20 - 105 - 3 - 3)) < 0.1)
  }

  test("what is to the left is louder in the left ear, by the axes of a head that is turned") {
    for ((place, turn) <- Seq((Pga3dPoint(5, 0, 0), 0.0), (Pga3dPoint(0, 0, 5), Math.PI / 2))) {
      val sound = new SoundWorld
      sound.play(tone(500), place, levelDb = 95, isLooped = true)
      val heard = record(sound)(_ => sound.next(dt, turned(turn)))
      def power(ear: Array[Float]): Double = ear.drop(24_000).map(sample => sample.toDouble * sample).sum
      assert(Math.abs(10 * Math.log10(power(heard.left) / power(heard.right)) - 10.9) < 0.2)
    }
  }

  test("two runs are equal to the bit") {
    def run(): SoundRecording = {
      val sound = new SoundWorld
      val sources = for (i <- 0 until 100) yield sound.play(tone(200 + 10 * i), Pga3dPoint(i, 0, 5), levelDb = 80, isLooped = true)
      sound.outside.effects = ArraySeq(new Compressor(), new LowPass(3000))
      record(sound) { frame =>
        for ((source, i) <- sources.zipWithIndex) source.place = Pga3dPoint(i - frame, 0, 5)
        sound.next(dt, still)
      }
    }
    val (one, two) = (run(), run())
    assert(one.left.sameElements(two.left) && one.right.sameElements(two.right) && one.peak > 0.01)
  }

  test("the loudest are heard, and one that is mixed goes only for one 3 dB louder") {
    val sound = new SoundWorld
    sound.settings = SoundSettings(heard = 16)
    val sources = for (i <- 0 until 40) yield sound.play(tone(500), Pga3dPoint(0, 0, 10 + i), levelDb = 80, isLooped = true)
    record(sound) { frame =>
      if (frame == 30) sources(20).place = Pga3dPoint(0, 0, 25)
      if (frame == 45) sources(20).place = Pga3dPoint(0, 0, 15)
      sound.next(dt, still)
      if (frame == 10 || frame == 44) assert(sources.indices.filter(i => sources(i).slot >= 0 && !sources(i).isLeaving) == (0 until 16))
      if (frame == 30) assert(sound.explain(sources(20)).startsWith("not heard: 16. of 16"))
      if (frame == 50) assert(sound.explain(sources(20)).startsWith("heard: 56 dB"))
    }
  }

  test("a clip that is not mixed goes on in time, and ends") {
    val sound = new SoundWorld
    sound.settings = SoundSettings(heard = 16)
    val quiet = sound.play(tone(500, seconds = 0.5), Pga3dPoint(0, 0, 100), levelDb = 60)
    for (i <- 0 until 16) sound.play(tone(500), Pga3dPoint(0, 0, 10), levelDb = 80, isLooped = true)
    val ended = new Array[Boolean](60)
    record(sound) { frame =>
      sound.next(dt, still)
      ended(frame) = quiet.hasEnded
    }
    // 0.29 s it is on its way
    assert(ended.indexOf(true) == 48)
  }

  test("a clip far away ends when its last sound has been heard") {
    val sound = new SoundWorld
    val source = sound.play(tone(500, seconds = 0.2), Pga3dPoint(0, 0, 100), levelDb = 90)
    val ended = new Array[Boolean](60)
    val heard = record(sound) { frame =>
      sound.next(dt, still)
      ended(frame) = source.hasEnded
    }
    val last = heard.left.lastIndexWhere(Math.abs(_) > 1e-6) / 48000.0
    assert(Math.abs(last - (0.2 + 100 / SoundAir().speed)) < 0.01)
    assert(Math.abs(ended.indexOf(true) * dt - last) < 0.06)
    assert(sound.explain(source) == "not heard: it has ended")
  }

  test("outputs of one voice are computed once a block, and heard together or not at all") {
    val voice = new CountingVoice
    val sound = new SoundWorld
    sound.settings = SoundSettings(heard = 16)
    val both = for (output <- 0 to 1) yield sound.add(new SoundSource(voice, Pga3dPoint(0, 0, 5), levelDb = 80, output = output))
    val others = for (i <- 0 until 16) yield sound.play(tone(500), Pga3dPoint(0, 0, 5), levelDb = 70, isLooped = true)
    record(sound) { _ =>
      sound.next(dt, still)
      assert(both.map(_.slot >= 0).distinct.size == 1)
      assert(others.count(_.slot >= 0) == 14)
    }
    // 60 frames, and what was on its way
    assert(voice.blocks == 188)
  }

  test("a voice has the controls of a frame within two blocks, evenly") {
    val voice = new CountingVoice
    val sound = new SoundWorld
    sound.add(new SoundSource(voice, Pga3dPoint(0, 0, 0), levelDb = 80))
    record(sound, frames = 10) { frame =>
      voice.told = if (frame < 5) 0 else 1
      sound.next(dt, still)
    }
    val rows = voice.rows.result()
    val rise = rows.dropWhile(_ == (0.0, 0.0))
    assert(rise.take(3) == Vector((0.0, 0.5), (0.5, 1.0), (1.0, 1.0)))
  }

  test("a voice that throws or makes nan is silent alone, and is asked again after a second") {
    val voice = new CountingVoice
    val sound = new SoundWorld
    val source = sound.add(new SoundSource(voice, Pga3dPoint(0, 0, 1), levelDb = 80))
    sound.play(tone(500), Pga3dPoint(0, 0, 5), levelDb = 80, isLooped = true)
    val heard = record(sound, frames = 90) { frame =>
      voice.isBroken = frame > 10 && frame < 20
      sound.next(dt, still)
      if (frame == 30) assert(sound.explain(source).contains("its voice fails: java.lang.ArithmeticException"))
    }
    assert(voice.blocks > 80 && voice.blocks < 110)
    assert(heard.left.forall(_.isFinite) && heard.levelDb(0.5, 0.9) > -60)
  }

  test("an effect and a space that throw are left out, and the rest is heard") {
    val sound = new SoundWorld
    sound.playFlat(tone(500), isLooped = true)
    sound.play(tone(500), Pga3dPoint(0, 0, 5), levelDb = 80, isLooped = true)
    sound.space = _ => throw new IllegalStateException("no walls")
    sound.flat.effects = ArraySeq((left: Array[Float], _: Array[Float]) => left(0) = Float.NaN)
    val heard = record(sound) { frame =>
      sound.next(dt, still)
      if (frame == 30) assert(sound.report.contains("no walls") && sound.report.contains("bus flat:") && sound.report.contains("an effect has failed"))
    }
    assert(heard.levelDb(0.3, 0.9) > -12)
  }

  test("a place that is no number is silent and spoils nothing") {
    val sound = new SoundWorld
    val source = sound.play(tone(500), Pga3dPoint(0, 0, 5), levelDb = 80, isLooped = true)
    val heard = record(sound) { frame =>
      source.place = if (frame > 20 && frame < 40) Pga3dPoint(Double.NaN, 0, 5) else Pga3dPoint(0, 0, 5)
      sound.next(dt, still)
      if (frame == 30) assert(sound.explain(source).contains("its place is no number"))
    }
    assert(heard.left.forall(_.isFinite))
    assert(heard.levelDb(0.5, 0.6) == Double.NegativeInfinity && heard.levelDb(0.8, 1) > -60)
  }

  test("explain tells the reason: nobody mixes, the reach, a bus, a pause, too quiet, another world") {
    val sound = new SoundWorld
    val bell = sound.play(tone(500), Pga3dPoint(0, 0, 640), levelDb = 80, isLooped = true)
    sound.next(dt, still)
    assert(sound.explain(bell) == "not heard: there is no SoundDevice")
    val whisper = sound.play(tone(500), Pga3dPoint(0, 0, 400), levelDb = 20, isLooped = true)
    record(sound, frames = 10) { frame =>
      if (frame == 5) bell.place = Pga3dPoint(0, 0, 10)
      if (frame == 7) sound.settings = sound.settings.withVolume("master", 0)
      if (frame == 8) sound.settings = SoundSettings()
      sound.next(if (frame == 9) 0 else dt, still)
      val expected = Map(4 -> "not heard: 640 m away, its reach is 500 m", 6 -> "heard: 60 dB at the ears", 7 -> "not heard: the bus master is silent", 9 -> "not heard in a pause; else 60 dB")
      for (words <- expected.get(frame)) assert(sound.explain(bell).startsWith(words))
      if (frame == 6) assert(sound.explain(whisper).startsWith("not heard: too quiet, below 5 dB"))
    }
    assert(new SoundWorld().explain(bell) == "not heard: it is not in this world, SoundWorld.add")
  }

  test("a world without a mixer lets clips end, and thousands of them leave nothing behind") {
    val sound = new SoundWorld
    val clip = tone(500, seconds = 0.1)
    val sources = for (i <- 0 until 2000) yield sound.play(clip, Pga3dPoint(0, 0, 5), levelDb = 80)
    val click = sound.playFlat(clip)
    for (_ <- 0 until 20) sound.next(dt, still)
    assert(sources.forall(_.hasEnded) && click.hasEnded && sources.head.voice.playing == null)
  }

  test("a carried source is as loud ahead at any speed, without a delay and a change of its tone") {
    val sound = new SoundWorld
    val engine = sound.play(tone(500), Pga3dPoint(0, 0, 2), levelDb = 80, isLooped = true)
    engine.isCarried = true
    val heard = record(sound, frames = 120) { frame =>
      val moved = Pga3dVector(0, 0, frame * frame * 0.01)
      engine.place = Pga3dPoint(0, 0, 2) + moved
      sound.next(dt, Pga3dTranslator.addVector(moved).toMotor)
    }
    assert(Math.abs(heard.toneAt(1.5) - 500) < 0.1)
    assert(Math.abs(heard.levelDb(0.2, 0.3) - heard.levelDb(1.8, 1.9)) < 0.2)
  }

  test("a sound from 10 km comes 29 s later with its tone") {
    val sound = new SoundWorld
    sound.play(tone(200), Pga3dPoint(0, 0, 10_000), levelDb = 170, isLooped = true, reach = 13_000)
    val heard = record(sound, frames = 1800)(_ => sound.next(dt, still))
    val audible = heard.peak * 0.05
    assert(Math.abs(heard.left.indexWhere(Math.abs(_) > audible) / 48000.0 - 10_000 / SoundAir().speed) < 0.02)
    assert(Math.abs(heard.toneAt(29.6) - 200) < 0.1)
  }

  test("a clip played before the first frame or in a pause is heard from its beginning") {
    val knock = SoundClip.of(0.3)(t => if (t < 0.008) 0.9 * Math.sin(2 * Math.PI * 1000 * t) else 0)
    def peak(playedIn: Int, isStill: Int => Boolean): Double = {
      val sound = new SoundWorld
      record(sound) { frame =>
        if (frame == playedIn) sound.play(knock, Pga3dPoint(0, 0, 1), levelDb = 90)
        sound.next(if (isStill(frame)) 0 else dt, still)
      }.peak
    }
    val whole = peak(playedIn = 0, _ => false)
    assert(Math.abs(peak(playedIn = 0, _ == 0) / whole - 1) < 0.02)
    assert(peak(playedIn = 20, frame => frame >= 15 && frame < 25) > 0.3 * whole)
  }

  test("16 voices of three outputs give way to 16 others, and none is heard by some of its outputs") {
    val sound = new SoundWorld
    sound.settings = SoundSettings(heard = 48)
    def voices(metres: Double, levelDb: Double) = Vector.fill(16)(new HummingVoice(outputs = 3)).map { voice =>
      for (output <- 0 to 2) yield sound.add(new SoundSource(voice, Pga3dPoint(0, 0, metres), levelDb, output))
    }
    val (first, second) = (voices(metres = 30, levelDb = 90), voices(metres = 40, levelDb = 60))
    record(sound, frames = 90) { frame =>
      if (frame == 60) for (source <- second.flatten) source.gain = 1000
      sound.next(dt, still)
      assert((first ++ second).forall(_.map(_.slot >= 0).distinct.size == 1))
      if (frame == 80) assert(second.flatten.forall(_.slot >= 0))
    }
  }

  test("what is loud and at the edge of its reach takes no place from what is heard") {
    val sound = new SoundWorld
    sound.settings = SoundSettings(heard = 16)
    val near = sound.play(tone(300), Pga3dPoint(0, 0, 10), levelDb = 60, isLooped = true)
    for (_ <- 0 until 16) sound.play(tone(300), Pga3dPoint(0, 0, 499), levelDb = 100, isLooped = true)
    record(sound, frames = 10) { _ =>
      sound.next(dt, still)
      assert(sound.explain(near).startsWith("heard: "))
    }
  }

  test("computed voices that come from afar all at once are rendered a few blocks at a time") {
    val sound = new SoundWorld
    val voices = Vector.fill(32)(new HummingVoice)
    for (voice <- voices) sound.add(new SoundSource(voice, Pga3dPoint(0, 0, 200), levelDb = 100))
    for (_ <- 0 until 60) sound.next(dt, still)
    val (tables, mixer) = sound.attach(isRecorded = true)
    val out = new Array[Float](2 * SoundBlock.frames)
    var most = 0
    for (block <- 1 to 120) {
      if (block % 3 == 1) {
        tables.recorded = (block - 1) * SoundBlock.seconds
        sound.next(3 * SoundBlock.seconds, still)
      }
      val before = voices.map(_.blocks).sum
      mixer.mix(block * SoundBlock.seconds, out)
      most = Math.max(most, voices.map(_.blocks).sum - before)
    }
    assert(most == 32 + 64 && out.exists(sample => Math.abs(sample) > 0.01))
  }

  test("an output that is too far to be heard does not hold up its neighbour") {
    val sound = new SoundWorld
    val voice = new HummingVoice(outputs = 2)
    sound.add(new SoundSource(voice, Pga3dPoint(0, 0, 5), levelDb = 90))
    sound.add(new SoundSource(voice, Pga3dPoint(0, 0, 20_000), levelDb = 90, output = 1))
    for (_ <- 0 until 600) sound.next(dt, still)
    val heard = record(sound)(_ => sound.next(dt, still))
    assert(heard.left.indexWhere(Math.abs(_) > 1e-3) < 4800)
  }

  test("a space is told of a new sound also when that was silent at first") {
    val sound = new SoundWorld
    var firsts = 0
    sound.space = heard => if (heard.isFirst) firsts += 1
    val voice = new HummingVoice(outputs = 2)
    sound.add(new SoundSource(voice, Pga3dPoint(0, 0, 5), levelDb = 90))
    val quiet = sound.add(new SoundSource(voice, Pga3dPoint(0, 0, 5), levelDb = 90, output = 1))
    quiet.gain = 0
    record(sound) { frame =>
      if (frame == 30) quiet.gain = 1
      sound.next(dt, still)
    }
    assert(firsts == 2)
  }
}

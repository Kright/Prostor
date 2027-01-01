package me.kright.prostor.sound

import me.kright.gametools.pga3d.*
import me.kright.prostor.sound.Equalizer as BusEqualizer
import me.kright.prostor.sound.Tones.still
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq

/** The examples of `sound/README.md`; that of a device is only compiled. */
class SoundReadmeSuite extends AnyFunSuite {
  /** compiled only: a suite opens no sound card */
  def begin(tower: Pga3dPoint, head: Pga3dMotor, dt: Double): Unit = {
    val sound = new SoundWorld
    val device = new SoundDevice(sound)
    val bell = sound.play(SoundClip.read(Path.of("bell.ogg")), tower, levelDb = 90)

    bell.place = tower
    sound.next(dt, head)

    device.close()
  }

  test("the scale of the README is heard a tone after the other, and again") {
    val sound = new SoundWorld
    val music = new SoundBus("music", parent = sound.flat)
    val scale = new SoundStream(new Scale)
    sound.playFlat(scale, music, isLooped = true)
    val heard = SoundRecording.of(sound, frames = 300, dt = 1.0 / 60)((_, dt) => sound.next(dt, still))
    for ((tone, at) <- Seq(220 -> 0.5, 440 -> 1.5, 880 -> 3.5, 220 -> 4.5)) assert(Math.abs(heard.toneAt(at) - tone) < 1)
    assert(scale.fault == null)
  }

  test("a siren that has gone by is lower") {
    val sound = new SoundWorld
    val tone = SoundClip.of(seconds = 1)(t => 0.5 * Math.sin(2 * Math.PI * 440 * t))
    val siren = sound.play(tone, Pga3dPoint(-30, 1, 5), levelDb = 100, isLooped = true)
    val heard = SoundRecording.of(sound, frames = 120, dt = 1.0 / 60) { (frame, dt) =>
      siren.place = Pga3dPoint(-30 + 0.5 * frame, 1, 5)
      sound.next(dt, still)
    }
    assert(heard.toneAt(0.2) > 470 && heard.toneAt(1.8) < 410)
  }

  test("a motor of the README turns as told, from two places, and a closed car dulls it") {
    val sound = new SoundWorld
    val (hood, pipe) = (Pga3dPoint(0, 0, 3), Pga3dPoint(0, 0, 7))
    val motor = new Motor
    val intake = sound.add(new SoundSource(motor, hood, levelDb = 85, output = 0))
    val exhaust = sound.add(new SoundSource(motor, pipe, levelDb = 95, output = 1))
    motor.rpm = 3000
    sound.outside.effects = ArraySeq(new LowPass(hertz = 900))
    val heard = SoundRecording.of(sound, frames = 60, dt = 1.0 / 60)((_, dt) => sound.next(dt, still))

    assert(Math.abs(heard.toneAt(0.6) - 100) < 1)
    assert(Seq(intake, exhaust).forall(sound.explain(_).nonEmpty))
  }

  test("the horn of the README is dull for who stands behind it") {
    val sound = new SoundWorld
    val horn = sound.play(SoundClip.of(seconds = 1)(t => 0.5 * Math.sin(2 * Math.PI * 6000 * t)), Pga3dPoint(0, 0, -5), levelDb = 90, isLooped = true)
    val heard = SoundRecording.of(sound, frames = 60, dt = 1.0 / 60) { (frame, dt) =>
      if (frame == 30) {
        horn.directivity = Directivity(lowDb = -3, highDb = -15, hertz = 700)
        horn.ahead = Pga3dVector(0, 0, -1)
      }
      sound.next(dt, still)
    }
    assert(Math.abs(heard.levelDb(0.6, 1) - heard.levelDb(0.2, 0.5) + 14.6) < 0.4)
  }

  test("the exposure of the README leaves what is quiet as it is, and gets used to what is loud") {
    def heard(levelDb: Double, isUsed: Boolean): SoundRecording = {
      val sound = new SoundWorld
      if (isUsed) {
        sound.outside.effects = ArraySeq(new Compressor(fromDb = -14, ratio = 20, byDb = 0, attack = 0.3, release = 2))
      }
      sound.play(SoundClip.of(seconds = 1)(t => 0.5 * Math.sin(2 * Math.PI * 400 * t)), Pga3dPoint(0, 0, 1), levelDb, isLooped = true)
      SoundRecording.of(sound, frames = 150, dt = 1.0 / 60)((_, dt) => sound.next(dt, still))
    }
    assert(heard(90, isUsed = true).left.sameElements(heard(90, isUsed = false).left))
    val (used, unused) = (heard(108, isUsed = true).levelDb(2), heard(108, isUsed = false).levelDb(2))
    assert(used < -12.5 && used > -14.5 && unused > -5)
  }

  test("the desk of the README: other effects, another parent, and no bus any more, while a motor runs") {
    val sound = new SoundWorld
    val car = new SoundBus("car", sound.outside)
    val tyres = new SoundBus("tyres", sound.outside)
    sound.add(new SoundSource(new HummingVoice, Pga3dPoint(0, 0, 3), levelDb = 90, bus = tyres))
    car.gain = 0.5
    val heard = SoundRecording.of(sound, frames = 120, dt = 1.0 / 60) { (frame, dt) =>
      if (frame >= 30 && frame < 60) {
        Desk.turnKnob(tyres)
      }
      if (frame == 60) {
        tyres.parent = car
      }
      if (frame == 80) {
        tyres.close()
      }
      sound.next(dt, still)
    }
    assert(Tones.roughness(heard.left, hertz = 300, from = 0.1) < 2.5)
    assert(Math.abs(heard.levelDb(1.6) - heard.levelDb(0.2, 0.45) - 20 * Math.log10(0.5)) < 0.1)
  }

  test("the equalizer of the README in a voice is heard as on its bus, and by the walls too, which do not get that of a bus") {
    def heard(isInVoice: Boolean, areWallsAlone: Boolean, db: Double = -20): Double = {
      val sound = new SoundWorld
      sound.fullScaleDb = 115
      sound.space = if (areWallsAlone) new WallSpace else TwoSpeakers
      sound.echoBus = new SoundBus("walls", parent = sound.master)
      sound.outside.gain = if (areWallsAlone) 0 else 1
      val equalizer = new BusEqualizer(bands = ArraySeq(EqualizerBand(hertz = 300, db)))
      sound.add(new SoundSource(if (isInVoice) new EqualizedVoice(new HummingVoice, equalizer) else new HummingVoice, Pga3dPoint(0, 0, 4), levelDb = 90))
      if (!isInVoice) sound.outside.effects = ArraySeq(equalizer)
      SoundRecording.of(sound, frames = 60, dt = 1.0 / 60)((_, dt) => sound.next(dt, still)).levelDb(0.5)
    }
    assert(Math.abs(heard(isInVoice = true, areWallsAlone = false) - heard(isInVoice = false, areWallsAlone = false)) < 0.01)
    assert(Math.abs(heard(isInVoice = false, areWallsAlone = true) - heard(isInVoice = false, areWallsAlone = true, db = 0)) < 0.01)
    assert(Math.abs(heard(isInVoice = true, areWallsAlone = true) - heard(isInVoice = false, areWallsAlone = true) + 20) < 0.01)
  }

  test("the bricks of the README fire a hundred times a second") {
    val fires = PulseTrain.even(ArraySeq(1.0, 0.8, 1.1, 0.9), seed = 1)
    val pipe = new Resonator(hertz = 160, octaves = 0.9)
    val breath = new NoiseBand(hertz = 1300, octaves = 2.5, seed = 2)
    var flowBefore = 0.0
    val samples = Array.fill(SoundBlock.rate) {
      val flow = fires.next(rounds = 3000.0 / 60 / 2 / SoundBlock.rate)
      val pascals = 40 * pipe.next(flow - flowBefore) + 0.02 * flow * breath.next()
      flowBefore = flow
      pascals.toFloat
    }
    val tone = new SoundRecording(samples, samples).toneAt(0.5)
    assert(Math.abs(tone / 100 - Math.rint(tone / 100)) < 0.02 && tone < 250, tone)
  }

  test("music from a file on a bus of its own, that a player turns down") {
    val sound = new SoundWorld
    val file = Files.createTempFile("prostor", ".wav").nn
    val made = SoundClip.of(seconds = 1)(t => 0.5 * Math.sin(2000 * t))
    new SoundRecording(made.left, made.right).writeWav(file)

    val music = new SoundBus("music", parent = sound.flat)
    val track = sound.playFlat(SoundStream.open(file), music, isLooped = true)
    track.gain = 0.7
    sound.settings = sound.settings.withVolume("music", 0.5)
    val kept = sound.settings.text
    sound.settings = SoundSettings().changedBy(kept)
    Files.delete(file)

    val heard = SoundRecording.of(sound, frames = 90, dt = 1.0 / 60)((_, dt) => sound.next(dt, still))
    assert(Math.abs(heard.peak - 0.5 * 0.7 * 0.5) < 0.01)
  }

  test("the button of the README holds the music and lets it go on, and after three seconds of it previous is its beginning") {
    val sound = new SoundWorld
    val track = sound.playFlat(new SoundStream(new Scale))
    val begun = new Array[Boolean](450)
    SoundRecording.of(sound, frames = begun.length, dt = 1.0 / 60) { (frame, dt) =>
      if (frame == 120 || frame == 360) {
        track.isHeld = !track.isHeld
      }
      val isBegun = track.heardSeconds > 3
      begun(frame) = isBegun
      sound.next(dt, still)
    }
    // four seconds it was held
    assert(Math.abs(begun.indexOf(true) - 420) <= 2)
  }
}


final class Scale extends SoundDecoder {
  val (rate, channels) = (44_100, 1)
  private var next = 0
  def read(samples: Array[Float]): Int = {
    val count = Math.min(samples.length / channels, 4 * rate - next)
    for (i <- 0 until count) samples(i) = (0.3 * Math.sin(2 * Math.PI * 220 * (1 + (next + i) / rate) * (next + i) / rate)).toFloat
    next += count
    count
  }
  def rewind(): Unit = next = 0
}


final class EqualizedVoice(voice: SoundVoice, equalizer: Equalizer) extends SoundVoice(voice.controls, outputs = 2) {
  def write(row: Array[Double]): Unit = voice.write(row)
  def render(block: SoundBlock): Unit = {
    voice.render(block)
    equalizer.process(block.pascals(0), block.pascals(1))
  }
}


/** outside of a suite, whose `Equalizer` is another */
object Desk {
  def turnKnob(tyres: SoundBus): Unit = {
    tyres.effects = ArraySeq(new Equalizer(highDb = -6), new Compressor(byDb = 9))
  }
}

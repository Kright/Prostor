package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.*
import me.kright.prostor.sound.*
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Using

/** The head in a world that sounds. The bound of a click is that of `ClickSuite` in `sound`. */
class AcousticWorldSuite extends AnyFunSuite {
  private val hertz = 300.0
  private val dt = 1.0 / 60

  private def hum(sound: SoundWorld, place: Pga3dPoint): SoundSource = sound.play(tone(hertz), place, levelDb = 90, isLooped = true)

  private def assertSmooth(heard: SoundRecording): Unit = {
    val worst = Math.max(roughness(heard.left, hertz, from = 0.1), roughness(heard.right, hertz, from = 0.1))
    info(f"$worst%.3f of the tone")
    assert(worst < 2.5)
  }

  /** a tone of 300 Hz through a head */
  private def recorded(place: Pga3dPoint, frames: Int = 90, quality: AcousticQuality = AcousticQuality.Usual)(frame: (Int, SoundWorld, AcousticWorld, SoundSource) => Unit): SoundRecording = {
    val sound = new SoundWorld
    Using.resource(new AcousticWorld(quality, Ears.Headphones)) { acoustics =>
      sound.space = acoustics
      val source = hum(sound, place)
      SoundRecording.of(sound, frames, dt)((i, _) => frame(i, sound, acoustics, source))
    }
  }

  for (quality <- Seq(AcousticQuality.Light, AcousticQuality.Usual)) test(s"$quality: a source that flies round the head, and one that flies over it, have no clicks") {
    for (up <- Seq(Pga3dVector(1, 0, 0), Pga3dVector(0, 1, 0))) assertSmooth(recorded(Pga3dPoint(0, 0, 3), frames = 240, quality) { (i, sound, _, source) =>
      val angle = 2 * Math.PI * i / 120
      source.place = Pga3dPoint(0, 0, 0) + Pga3dVector(0, 0, 3 * Math.cos(angle)) + up * (3 * Math.sin(angle))
      sound.next(dt, still)
    })
  }

  test("a source that flies through the head has no clicks") {
    assertSmooth(recorded(Pga3dPoint(3, 0.05, 0)) { (i, sound, _, source) =>
      source.place = Pga3dPoint(3 - i * 0.066, 0.05, 0)
      sound.next(dt, still)
    })
  }

  test("ears that are changed while it sounds are crossfaded, also back in the middle of it") {
    val heard = recorded(Pga3dPoint(-3, 0, 0)) { (i, sound, acoustics, _) =>
      acoustics.ears = if ((i >= 30 && i < 50) || i == 70) Ears.Speakers else Ears.Headphones
      sound.next(dt, still)
    }
    assertSmooth(heard)
  }

  test("a stop, a pause, a jump and another view do not click, though a head rings on") {
    for (what <- Seq("stop", "pause", "jump", "cut")) {
      info(what)
      assertSmooth(recorded(Pga3dPoint(3, 0, 1)) { (i, sound, _, source) =>
        if (i == 40 && what == "stop") source.stop()
        if (i >= 40 && what == "jump") source.place = Pga3dPoint(if (i % 2 == 0) -10 else 10, 0, 5)
        sound.next(if (what == "pause" && i >= 40 && i < 60) 0 else dt, still, isCut = what == "cut" && i == 40)
      })
    }
  }

  test("after a close two speakers go on") {
    val heard = recorded(Pga3dPoint(3, 0, 0)) { (i, sound, acoustics, _) =>
      if (i == 40) acoustics.close()
      sound.next(dt, still)
    }
    val sound = new SoundWorld
    hum(sound, Pga3dPoint(3, 0, 0))
    val plain = SoundRecording.of(sound, 90, dt)((_, _) => sound.next(dt, still))
    assertSmooth(SoundRecording(heard.left.take(30_000), heard.right.take(30_000)))
    val from = 40 * 800 + 8 * SoundBlock.frames
    assert(heard.left.drop(from).sameElements(plain.left.drop(from)) && heard.right.drop(from).sameElements(plain.right.drop(from)))
  }

  test("ears are changed and the head is closed by one thread while another mixes") {
    for (round <- 0 until 20) {
      val sound = new SoundWorld
      val acoustics = new AcousticWorld(if (round % 2 == 0) AcousticQuality.Light else AcousticQuality.Usual, Ears.Headphones)
      sound.space = acoustics
      for (i <- 0 until 16) hum(sound, Pga3dPoint(i - 8, 0, 3))
      val mixer = new MixerByHand(sound)
      @volatile var isOver = false
      var isFinite = true
      val thread = Thread.ofPlatform.start { () =>
        while (!isOver) {
          mixer.frame(still, blocks = 3)
          isFinite &= mixer.isFinite
        }
      }.nn
      for (i <- 0 until 10) {
        acoustics.ears = if (i % 2 == 0) Ears.Speakers else Ears.Headphones
        Thread.sleep(1)
      }
      acoustics.close()
      Thread.sleep(2)
      isOver = true
      thread.join()
      assert(isFinite && !sound.report.contains("failed"), sound.report)
    }
  }

  test("a head that nobody has heard, or whose mixer has stopped, is closed too, and twice") {
    val unused = new AcousticWorld(AcousticQuality.Light, Ears.Headphones)
    unused.close()
    unused.close()
    val sound = new SoundWorld
    val acoustics = new AcousticWorld(AcousticQuality.Light, Ears.Headphones)
    sound.space = acoustics
    hum(sound, Pga3dPoint(3, 0, 0))
    SoundRecording.of(sound, 10, dt)((_, _) => sound.next(dt, still))
    acoustics.close()
    assert(SoundRecording.of(sound, 30, dt)((_, _) => sound.next(dt, still)).levelDb(0.2, 0.4) > -40)
  }
}

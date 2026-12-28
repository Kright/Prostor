package me.kright.prostor.sound

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Using

/** By the silent driver of SDL alone: nobody's loudspeakers belong to a suite. */
class SoundDeviceSuite extends AnyFunSuite {
  private val driver = "dummy"

  private def threads: Set[String] = {
    import scala.jdk.CollectionConverters.*
    Thread.getAllStackTraces.keySet.asScala.map(_.getName).filter(_.startsWith("sound")).toSet
  }

  /** a loop of 60 frames a second */
  private def run(sound: SoundWorld, frames: Int)(frame: Int => Unit): Unit = for (i <- 0 until frames) {
    frame(i)
    sound.next(1.0 / 60, still)
    Thread.sleep(16)
  }

  test("a device plays what a recording would have, on threads of its own that end with it") {
    // on a machine with other work a card may come late, which is no fault of what is played: one second of six has to be right
    val wrongs = Iterator.continually(wrongInSecond()).take(6).takeWhile(_.nonEmpty).toVector
    assert(wrongs.length < 6, wrongs.mkString("; "))
  }

  /** what is wrong with a second that a device has played, empty if nothing */
  private def wrongInSecond(): String = {
    val sound = new SoundWorld
    val siren = sound.play(tone(500), Pga3dPoint(0, 0, 10), levelDb = 95, isLooped = true)
    val wrong = Using.resource(new SoundDevice(sound, keepSeconds = 1, driver = driver)) { device =>
      run(sound, frames = 90)(_ => ())
      assert(device.refusal == null)
      assert(threads == Set("sound", "sound files"))
      assert(sound.explain(siren).startsWith("heard: 75 dB"))

      val heard = device.last
      val (seconds, tone, level, rough) = (heard.seconds, heard.toneAt(0.5), heard.levelDb(), roughness(heard.left, 500))
      info(f"a load of ${100 * device.load}%.1f %%, ${device.gaps} gaps")
      val isRight = Math.abs(seconds - 1) < 0.01 && Math.abs(tone - 500) < 0.1 && Math.abs(level - (95 - 20 - 105 - 3 - 3)) < 0.1 && rough < 1.05
      if (isRight) "" else s"$seconds s, $tone Hz, $level dB, a roughness of $rough, ${device.gaps} gaps"
    }
    assert(threads.isEmpty)
    assert(sound.explain(siren) == "not heard: there is no SoundDevice")
    wrong
  }

  test("a stream is decoded beside, and one device comes after another") {
    val sound = new SoundWorld
    val music = sound.playFlat(SoundStream.of(getClass.getResourceAsStream("two-tones.ogg").nn.readAllBytes, "two-tones.ogg"), isLooped = true)
    for (_ <- 0 until 2) Using.resource(new SoundDevice(sound, keepSeconds = 2, driver = driver)) { device =>
      run(sound, frames = 150)(_ => ())
      assert(Math.abs(device.last.toneAt(1) - 440) < 1 || Math.abs(device.last.toneAt(1) - 660) < 1)
      assert(!sound.report.contains("too late"))
    }
    assert(!music.hasEnded)
  }

  test("a driver or a card that is not there is told, and the game goes on: clips end and it is asked again") {
    val sound = new SoundWorld
    Using.resource(new SoundDevice(sound, keepSeconds = 1, driver = "no such driver")) { device =>
      val click = sound.play(tone(500, seconds = 0.2), Pga3dPoint(0, 0, 1), levelDb = 90)
      run(sound, frames = 60)(_ => ())
      assert(device.refusal != null)
      assert(click.hasEnded && device.last.peak > 0.001)
      assert(sound.report.contains("no card: "))
    }

    val other = new SoundWorld
    other.settings = SoundSettings(device = "a card of another computer")
    Using.resource(new SoundDevice(other, driver = driver)) { device =>
      run(other, frames = 20)(_ => ())
      assert(String.valueOf(device.refusal) == "there is no sound card \"a card of another computer\" now, the usual one plays")
      other.settings = SoundSettings()
      run(other, frames = 20)(_ => ())
      assert(device.refusal == null)
      other.settings = SoundSettings(device = SoundDevice.names(driver).head)
      run(other, frames = 20)(_ => ())
      assert(device.refusal == null)
    }
  }

  test("the names of the cards are asked for while a device opens and closes") {
    for (i <- 0 until 100) Using.resource(new SoundDevice(new SoundWorld, driver = driver)) { device =>
      assert(SoundDevice.names(driver).nonEmpty)
      Thread.sleep(i % 5)
      assert(device.refusal == null)
    }
  }

  test("closing it twice, before the first frame and beside another world is nothing special, two for one world are refused") {
    val (one, two) = (new SoundWorld, new SoundWorld)
    val first = new SoundDevice(one, driver = driver)
    val second = new SoundDevice(two, driver = driver)
    assert(intercept[IllegalArgumentException](new SoundDevice(one, driver = driver)).getMessage.nn.contains("one SoundDevice or SoundRecording at a time"))
    first.close()
    first.close()
    second.close()
    assert(threads.isEmpty)
    SoundRecording.of(one, frames = 1, dt = 0.01)((_, dt) => one.next(dt, still))
  }
}

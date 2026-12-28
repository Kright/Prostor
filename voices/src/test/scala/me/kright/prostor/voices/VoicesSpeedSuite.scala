package me.kright.prostor.voices

import me.kright.prostor.sound.{SoundBlock, SoundVoice}
import org.scalatest.funsuite.AnyFunSuite

/** The bounds are wide, for the machine may be busy; what was measured is in DESIGN.md. */
class VoicesSpeedSuite extends AnyFunSuite {
  private def medianUs(count: Int)(body: Int => Unit): Double = {
    val times = Array.tabulate(count) { i =>
      val from = System.nanoTime()
      body(i)
      (System.nanoTime() - from) / 1000.0
    }
    times.drop(count / 2).sorted.apply(count / 4)
  }

  private def running(sound: EngineSound): EngineVoice = {
    val voice = new EngineVoice(sound)
    voice.rpm = 3000
    voice.load = 1
    voice.throttle = 1
    voice
  }

  private def slipping: TyreVoice = {
    val voice = new TyreVoice(seed = 1)
    voice.rolling = 20
    voice.slip = 3
    voice
  }

  private def blowing: WindVoice = {
    val voice = new WindVoice
    voice.speed = 40
    voice
  }

  private def turning: PropellerVoice = {
    val voice = new PropellerVoice
    voice.rpm = 2000
    voice.load = 1
    voice
  }

  private def whining: GearVoice = {
    val voice = new GearVoice
    voice.rpm = 3000
    voice.load = 1
    voice.gear = 3
    voice
  }

  for ((name, voice) <- Seq[(String, SoundVoice)]("an engine of four" -> running(EngineSound.four), "one of eight" -> running(EngineSound.eight), "a diesel" -> running(EngineSound.diesel),
    "an exhaust alone" -> running(EngineSound.four.copy(intake = DuctSound.none, block = BlockSound.none, body = BodySound.none)), "a tyre" -> slipping, "the wind" -> blowing, "a propeller" -> turning, "a gearbox" -> whining)) {
    test(s"$name is computed in a small part of a block") {
      val block = new SoundBlock(voice.controls, voice.outputs)
      voice.write(block.from)
      voice.write(block.to)
      val us = medianUs(10_000)(_ => voice.render(block))
      info(f"$us%.0f µs a block, ${100 * us / 5333}%.2f %% of a core")
      assert(us < 700)
    }
  }

  test("another value costs the loop little, one that has been taken before next to nothing") {
    val voice = running(EngineSound.four)
    val first = medianUs(400)(i => voice.sound = EngineSound.four.withNumber("exhaust.silencer", 1000 + i))
    val again = medianUs(2000)(i => voice.sound = if (i % 2 == 0) EngineSound.four else EngineSound.six)
    val tyre = slipping
    val ofTyre = medianUs(400)(i => tyre.sound = TyreSound(squealHertz = 1000 + i))
    info(f"$first%.0f µs for an engine that is new, $again%.0f for one that is not, $ofTyre%.0f for a tyre")
    assert(first < 30_000 && again < 1000 && ofTyre < 1000)
  }
}

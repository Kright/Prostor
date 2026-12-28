package me.kright.prostor.voices

import me.kright.prostor.voices.VoiceLab.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class PropellerVoiceSuite extends AnyFunSuite {
  private def propeller(sound: PropellerSound, rpm: Double, load: Double = 1, aside: Double = 1): Array[Float] = {
    val voice = new PropellerVoice(sound)
    voice.rpm = rpm
    voice.load = load
    voice.aside = aside
    play(voice, seconds = 2)(_ => ()).head
  }

  /** at which its tips have 0.85 of the speed of sound */
  private def usual(sound: PropellerSound): Double = 0.85 * 343 / (2 * Math.PI * sound.radius) * 60

  test("whatever its size and blades it has its level under full load, blades that go by are its tone, and it is louder from its side") {
    for (sound <- Seq(PropellerSound(), PropellerSound(blades = ArraySeq(1, 1, 1), radius = 0.9, levelDb = 100), PropellerSound(blades = ArraySeq(1, 1, 1, 1, 1), radius = 6, noise = 3))) {
      val (rpm, blades) = (usual(sound), sound.blades.size)
      val samples = propeller(sound, rpm)
      assert(Math.abs(levelDb(samples) - sound.levelDb) < 0.7, sound)
      assert((1 until blades).forall(order => toneDb(samples, order * rpm / 60) < toneDb(samples, blades * rpm / 60) - 15), sound)
      assert(levelDb(samples) > levelDb(propeller(sound, rpm, aside = 0)) + 3 && levelDb(samples) > levelDb(propeller(sound, rpm, load = 0)) + 5)
    }
  }

  test("blades that are unlike are heard once a turn, its noise between its tones, its wander as uneven turns") {
    val alike = PropellerSound(blades = ArraySeq(1, 1), noise = 0, wander = 0)
    def turn(sound: PropellerSound): Double = toneDb(propeller(sound, 1800), 30)
    assert(turn(alike.copy(blades = ArraySeq(1, 0.7))) > turn(alike) + 10)
    def unlike(sound: PropellerSound): Double = unlikeness(propeller(sound, 1800), 1.0 / 30)
    assert(unlike(alike.copy(noise = 3)) > unlike(alike) + 0.1 && unlike(alike.copy(wander = 0.03)) > unlike(alike) + 0.05)
  }

  test("one that stands is silent, one told nonsense is finite") {
    assert(propeller(PropellerSound(), rpm = 0).forall(_ == 0))
    for (wrong <- Seq(Double.NaN, Double.PositiveInfinity, -1.0, 1e300)) assert(propeller(PropellerSound(), wrong, wrong, wrong).forall(_.isFinite))
  }
}

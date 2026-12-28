package me.kright.prostor.voices

import me.kright.prostor.voices.VoiceLab.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class GearVoiceSuite extends AnyFunSuite {
  private def gears(sound: GearSound = GearSound.road, rpm: Double = 3000, load: Double = 1, gear: Int = 3): Array[Float] = {
    val voice = new GearVoice(sound)
    voice.rpm = rpm
    voice.load = load
    voice.gear = gear
    play(voice, seconds = 2)(_ => ()).head
  }

  private val quiet = -100.0

  test("the tones are of the teeth: in each gear another one by its pair, and that of the axle in all of them, by the revolutions of the drive shaft") {
    val road = GearSound.road
    for (gear <- 1 to 6; rpm <- Seq(1500.0, 3300.0)) {
      val samples = gears(rpm = rpm, gear = gear)
      val (own, axle) = (rpm / 60 * road.gears(gear - 1).driven, rpm / 60 * road.axle.driving)
      val level = road.levelDb - 20 * Math.log10(road.fullRpm / rpm)
      assert(Math.abs(toneDb(samples, own) - level) < 0.5, s"$gear at $rpm")
      assert(Math.abs(toneDb(samples, axle) - level - road.axle.moreDb) < 0.5, s"$gear at $rpm")
      assert(toneDb(samples, own * 1.13) < level - 40)
    }
    assert(Math.abs(toneDb(gears(gear = -1), 50 * road.reverse.driven) - toneDb(gears(gear = 3), 50 * road.gears(2).driven) - road.reverse.moreDb) < 0.5)
    assert(java.util.Arrays.equals(gears(gear = 9), gears(gear = 6)) && java.util.Arrays.equals(gears(rpm = -3000), gears(rpm = 3000)))
  }

  test("at rest, without a load and in no gear all is silent; half the load takes 6 dB, and a car that drives its engine whines by `coast`") {
    for (silent <- Seq(gears(rpm = 0), gears(load = 0), gears(gear = 0), gears(load = Double.NaN), gears(rpm = Double.NaN))) assert(silent.forall(_ == 0))
    val full = levelDb(gears())
    assert(Math.abs(full - levelDb(gears(load = 0.5)) - 6) < 0.1 && Math.abs(full - levelDb(gears(load = -1)) - 4.4) < 0.1)
    assert(Math.abs(full - levelDb(gears(GearSound(coast = 0.1), load = -1)) - 20) < 0.1)
    assert(gears(rpm = Double.PositiveInfinity, load = 1e300).forall(_.isFinite))
  }

  test("each number does what its name says, and nothing is over mostDb") {
    val own = 50 * GearSound.road.gears(2).driven
    def over(sound: GearSound, hertz: Double): Double = toneDb(gears(sound), hertz) - toneDb(gears(sound), own)
    assert(over(GearSound(overtones = 0.6), 2 * own) > over(GearSound.road, 2 * own) + 8)
    val engineTurn = 50 * GearSound.road.gears(2).ratio
    assert(over(GearSound(wavers = 0.5), own + engineTurn) > over(GearSound.road, own + engineTurn) + 8)
    assert(Math.abs(toneDb(gears(GearSound(gears = ArraySeq(GearPair(20, 31, moreDb = 5))), gear = 1), 50 * 31) - toneDb(gears(), own) - 5) < 0.1)
    assert(toneDb(gears(GearSound(axle = GearPair(10, 39, quiet))), 500) < toneDb(gears(), 500) - 40)
    assert(Math.abs(levelDb(gears(GearSound(fullRpm = 2000))) - levelDb(gears()) - 6) < 0.1)
    for (sound <- Seq(GearSound.road, GearSound.straight); gear <- -1 to 6) assert(levelDb(gears(sound, rpm = sound.fullRpm, gear = gear)) < sound.mostDb)
    assert(levelDb(gears(GearSound.straight)) > levelDb(gears()) + 18)
    assert(GearSound.road.gears.zip(Seq(3.7, 2.2, 1.5, 1.2, 0.94, 0.74)).forall((pair, told) => Math.abs(pair.ratio / told - 1) < 0.02))
  }

  test("a change of gear, with the load on or through none, does not click, and the old tone is gone in 21 ms") {
    val voice = new GearVoice
    voice.rpm = 3000
    voice.load = 1
    val samples = play(voice, seconds = 2)(time => voice.gear = if (time < 1) 2 else if (time < 1.5) 3 else 0).head
    val sharpest = corners(samples)
    assert(sharpest.slice(95, 160).max < 1.1 * sharpest.slice(20, 90).max)
    val old = samples.slice(48_000 + 1500, 48_000 + 13_500)
    assert(toneDb(old, 50 * 42) < toneDb(old, 50 * 35) - 30 && samples.drop(78_000).forall(_ == 0))
  }
}

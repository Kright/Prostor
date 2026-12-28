package me.kright.prostor.voices

import me.kright.prostor.sound.SoundRecording
import me.kright.prostor.voices.VoiceLab.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class TyreVoiceSuite extends AnyFunSuite {
  private val usual = TyreSound()

  test("each of its three sounds has the level that is told: a squeal at slipFull, rubbing at twice of it, rolling at 14 m/s") {
    val quiet = usual.copy(squealDb = 0, rubDb = 0, rollDb = 0)
    assert(Math.abs(levelDb(tyre(quiet.copy(squealDb = 94), slip = usual.slipFull)) - 94) < 1.5)
    // its silencer takes the upper part of a noise that is wide
    val (rubs, rolls) = (levelDb(tyre(quiet.copy(rubDb = 80), slip = 2 * usual.slipFull)), levelDb(tyre(quiet.copy(rollDb = 74), rolling = 14)))
    info(f"$rubs%.1f dB of 80 and $rolls%.1f of 74")
    assert(Math.abs(rubs + 2 - 80) < 1 && Math.abs(rolls + 1.5 - 74) < 1)
    assert(Math.abs(levelDb(tyre(usual, rolling = 28)) - levelDb(tyre(usual, rolling = 14)) - 9) < 0.5)
  }

  test("it squeals from slipFrom on, whatever a game counts its slip in, and never over mostDb") {
    for (sound <- Seq(usual, usual.copy(slipFrom = 0.8, slipFull = 1.5))) {
      def squeals(slip: Double): Double = octaveDb(tyre(sound, slip = slip), sound.squealHertz)
      assert(squeals(sound.slipFrom) < 70 && squeals(sound.slipFull) > 90)
      for (slip <- Seq(1.0, 2.0, 5.0, 20.0)) assert(levelDb(tyre(sound, rolling = 40, slip = slip * sound.slipFull)) < sound.mostDb)
    }
  }

  test("its tone is squealHertz, higher by `tone`, and lower under a load") {
    def hertz(sound: TyreSound, tone: Double = 1, load: Double = 1): Double = {
      val samples = tyre(sound.copy(spread = 0, rubDb = 0), slip = sound.slipFull, tone = tone, load = load)
      val tones = Seq(0.5, 1.0, 1.5, 2.0, 2.5).map(new SoundRecording(samples, samples).toneAt(_))
      tones.sum / tones.size
    }
    assert(Math.abs(hertz(usual) / 1300 - 1) < 0.03 && Math.abs(hertz(usual.copy(squealHertz = 600)) / 600 - 1) < 0.03)
    assert(Math.abs(hertz(usual, tone = 1.3) / hertz(usual) - 1.3) < 0.04 && hertz(usual, load = 1.8) < 0.95 * hertz(usual))
  }

  test("spread rasps, overtones make a horn, humHertz and silencer move what rolls") {
    def squeal(sound: TyreSound): Array[Float] = tyre(sound.copy(rubDb = 0), slip = sound.slipFull)
    assert(bandDb(squeal(usual.copy(spread = 0.3)), 1550, 1900) > bandDb(squeal(usual.copy(spread = 0)), 1550, 1900) + 10)
    assert(octaveDb(squeal(usual.copy(overtones = 1)), 2600) > octaveDb(squeal(usual.copy(overtones = 0.1)), 2600) + 8)
    def over(sound: TyreSound): Double = {
      val samples = tyre(sound, rolling = 20)
      octaveDb(samples, 2000) - octaveDb(samples, 250)
    }
    assert(over(usual.copy(humHertz = 300)) < over(usual) - 5 && over(usual.copy(silencer = 800)) < over(usual) - 5)
  }

  test("stones knock as often as they come under the wheel, bumps rumble, grass swishes and lets nothing squeal") {
    val seams = tyre(usual, rolling = 20, road = RoadSound(hum = 0, knocks = 3, stone = 0.2, unevenness = 0))
    assert(Seq(93.0, 107.0).forall(beside => toneDb(seams, 100) > toneDb(seams, beside) + 20))
    def knock(stone: Double): Double = corners(tyre(usual, rolling = 20, road = RoadSound(hum = 0, knocks = 3, stone = stone))).max
    assert(knock(5) > 0.5 * knock(0.2), "a seam knocks however far the next one is")
    def low(road: RoadSound): Double = octaveDb(tyre(usual, rolling = 20, road = road), 85)
    assert(low(RoadSound(bumps = 2)) > low(RoadSound.asphalt) + 10)
    assert(levelDb(tyre(usual, slip = 4, road = RoadSound.grass)) < levelDb(tyre(usual, slip = 4)) - 10)
    val (soft, high) = (RoadSound(hum = 0, swish = 2), RoadSound(hum = 0, swish = 2, swishHertz = 1500))
    def swishes(road: RoadSound): Double = {
      val samples = tyre(usual, rolling = 20, road = road)
      octaveDb(samples, 1500) - octaveDb(samples, 330)
    }
    assert(swishes(high) > swishes(soft) + 6)
    assert(octaveDb(tyre(usual, slip = 10, road = RoadSound(squeal = 0, rub = 3)), 1100) > octaveDb(tyre(usual, slip = 10, road = RoadSound(squeal = 0)), 1100) + 8)
  }

  test("what rings in the tyre is heard on stones") {
    val high = usual.copy(rings = ArraySeq(RingSound(600, 0.5, 3)))
    def rings(sound: TyreSound): Double = octaveDb(tyre(sound, rolling = 10, road = RoadSound(hum = 0, knocks = 1)), 600)
    assert(rings(high) > rings(usual) + 6)
  }

  test("one that stands or hangs in the air is silent, one told nonsense stays finite and sounds as before after it") {
    assert(tyre(usual).forall(_ == 0) && levelDb(tyre(usual, rolling = 30, slip = 10, load = 0)) == Double.NegativeInfinity)
    val voice = new TyreVoice(usual, seed = 1)
    val nonsense = Seq(Double.NaN, Double.PositiveInfinity, Double.NegativeInfinity, -1.0, 1e300)
    val samples = play(voice, seconds = 4) { time =>
      val wrong = nonsense((time * 90).toInt.abs % nonsense.size)
      val isWrong = time < 1
      voice.rolling = if (isWrong) wrong else 14
      voice.slip = if (isWrong) wrong else 0
      voice.load = if (isWrong) wrong else 1
      voice.tone = if (isWrong) wrong else 1
      voice.road = if (time < 1 && (time * 13).toInt % 2 == 0) RoadSound.kerb else RoadSound.asphalt
    }.head
    assert(samples.forall(_.isFinite))
    assert(Math.abs(levelDb(samples.drop(2 * 48000)) - levelDb(tyre(usual, rolling = 14))) < 0.5)
  }
}

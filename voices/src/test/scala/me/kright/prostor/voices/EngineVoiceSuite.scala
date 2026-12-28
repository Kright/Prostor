package me.kright.prostor.voices

import me.kright.prostor.voices.VoiceLab.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class EngineVoiceSuite extends AnyFunSuite {
  /** every round the same, but for what a test changes */
  private val even = EngineSound(firings = EngineSound.even(4), exhaust = DuctSound.exhaust.copy(strengths = ArraySeq(1), noise = 0), unevenness = 0, stumble = 0, wander = 0)

  private def exhaust(sound: EngineSound, rpm: Double = 3000, load: Double = 1): Array[Float] = engine(sound, rpm, load)(EngineVoice.exhaust)

  test("whatever its cylinders, pipes and noise, at its limit under full load each output has the level that is told") {
    val five = EngineSound(firings = EngineSound.even(5), exhaust = DuctSound.exhaust.copy(levelDb = 110, rings = ArraySeq(RingSound(300, 0.5)), noise = 3), block = BlockSound(levelDb = 80, knock = 2), limitRpm = 9000)
    val single = EngineSound(firings = ArraySeq(0.0), intake = DuctSound.intake.copy(levelDb = 70, rings = ArraySeq.empty), hum = 5, idleRpm = 1200, limitRpm = 12_000)
    for ((name, sound) <- Seq("four" -> EngineSound.four, "six" -> EngineSound.six, "eight" -> EngineSound.eight, "diesel" -> EngineSound.diesel, "five" -> five, "single" -> single)) {
      val heard = engine(sound, sound.limitRpm, load = 1).map(levelDb)
      val told = Seq(sound.intake.levelDb, sound.exhaust.levelDb, sound.block.levelDb, sound.body.levelDb)
      assert(heard.zip(told).forall((is, asked) => Math.abs(is - asked) < 0.7), s"$name: ${heard.toSeq}, not $told")
    }
  }

  test("so many cylinders at even distances give one tone, half as many times a turn; those that are unlike, or not evenly apart, growl under it") {
    for (cylinders <- Seq(1, 3, 4, 6, 8, 12)) {
      val samples = exhaust(even.copy(firings = EngineSound.even(cylinders)))
      val orders = (1 to 2 * cylinders).map(half => toneDb(samples, half / 2.0 * 50))
      assert(orders.indices.filter(i => (i + 1) % cylinders != 0).forall(orders(_) < orders.max - 40), s"$cylinders: $orders")
    }
    def growl(sound: EngineSound): Double = toneDb(exhaust(sound), 50) - toneDb(exhaust(sound), 100)
    assert(growl(even.copy(exhaust = even.exhaust.copy(strengths = ArraySeq(1.0, 0.7)))) > -25)
    assert(growl(even.copy(firings = ArraySeq(0.0, 0.2, 0.5, 0.7))) > -25)
  }

  test("pipes of unequal length are heard as their ways are late by 560 m/s, at any revolutions; as long ones as they like, if all are, change nothing") {
    val plain = even.copy(hum = 0)
    def piped(pipes: Double*) = plain.copy(exhaust = even.exhaust.copy(pipes = ArraySeq(pipes*)))
    val metres = 0.5
    for (rpm <- Seq(2000.0, 4000.0, 7000.0)) {
      def under(sound: EngineSound): Double = toneDb(exhaust(sound, rpm), rpm / 60 * 3) - toneDb(exhaust(sound, rpm), rpm / 60 * 2)
      def angle(order: Int): Double = Math.PI * order * rpm / 60 * metres / 560
      // of two cylinders each push stands alone; of four, every second one late, the odd tones are what is left of them
      val formula = under(plain.copy(firings = EngineSound.even(2))) + 20 * Math.log10(Math.sin(angle(3)) / Math.cos(angle(2)))
      val heard = under(piped(0.3, 0.3 + metres))
      info(f"$rpm%.0f in a minute: the third order $heard%.1f dB over the second, by the formula $formula%.1f")
      assert(Math.abs(heard - formula) < 0.5)
    }
    assert(java.util.Arrays.equals(exhaust(piped(2.0)), exhaust(plain)))
    assert(exhaust(piped(0, 10), rpm = 30_000).forall(_.isFinite))
  }

  test("the named ones differ as their engines do: the fourth part of a turn, the third, the banks of a V, the knock of a diesel") {
    def order(sound: EngineSound, times: Double): Double = toneDb(exhaust(sound, 2500), times * 2500 / 60)
    val Seq(four, six, eight) = Seq(EngineSound.four, EngineSound.six, EngineSound.eight).map(sound => (times: Double) => order(sound, times))
    assert(four(2) > four(3) + 20 && six(3) > six(2) + 20 && six(3) > six(1.5) + 20)
    assert(eight(4) > eight(2) + 10 && eight(1.5) > eight(4) - 20 && eight(2.5) > eight(4) - 20)
    assert(Seq(EngineSound.four, EngineSound.diesel).map(sound => levelDb(engine(sound, sound.idleRpm, load = 0)(EngineVoice.block))).reduce((petrol, diesel) => petrol - diesel) < -25)
  }

  test("inOrder tells when each cylinder fires, and refuses one that is told twice or not at all") {
    assert(EngineSound.inOrder(1, 3, 4, 2) == ArraySeq(0, 0.75, 0.25, 0.5))
    for (wrong <- Seq(Seq(1, 1, 2), Seq(1, 3), Seq(0, 1))) intercept[IllegalArgumentException](EngineSound.inOrder(wrong*))
  }

  private def over(high: Double, low: Double)(samples: Array[Float]): Double = octaveDb(samples, high) - octaveDb(samples, low)

  private def turn(rpm: Double)(samples: Array[Float]): Double = 100 * unlikeness(samples, 120 / rpm)

  for (trial <- Seq(
    EngineTrial("exhaust.silencer", 900, by = -6)(over(2000, 125)),
    EngineTrial("exhaust.noise", 4, by = 5)(turn(3000)),
    EngineTrial("exhaust.noiseHertz", 300, by = -3, base = even.withNumber("exhaust.noise", 5))(samples => over(2000, 250)(samples)),
    EngineTrial("exhaust.closed", 0.9, by = 4, load = 0)(levelDb),
    EngineTrial("exhaust.rings.0.hertz", 1200, by = 10, base = even.copy(exhaust = even.exhaust.copy(rings = ArraySeq(RingSound(300, 0.5)))))(over(1200, 300)),
    EngineTrial("exhaust.rings.4.share", 2, by = 5)(over(1000, 125)),
    EngineTrial("exhaust.strengths.1", 0.3, by = 8)(samples => toneDb(samples, 25)),
    EngineTrial("exhaust.pipes.1", 1, by = 10, base = even)(samples => toneDb(samples, 25)),
    EngineTrial("intake.closed", 1, by = 6, load = 0, output = EngineVoice.intake)(levelDb),
    EngineTrial("intake.silencer", 700, by = -6, output = EngineVoice.intake)(over(2000, 250)),
    EngineTrial("block.valvesHertz", 1000, by = -6, output = EngineVoice.block)(over(4000, 1000)),
    EngineTrial("block.valves", 5, by = -2, base = EngineSound.diesel, output = EngineVoice.block)(over(500, 4000)),
    EngineTrial("block.knock", 0, by = -10, base = EngineSound.diesel, output = EngineVoice.block)(over(500, 4000)),
    EngineTrial("body.strengths.1", 0.1, by = 5, output = EngineVoice.body)(samples => toneDb(samples, 25) - toneDb(samples, 100)),
    EngineTrial("body.silencer", 60, by = -5, output = EngineVoice.body)(over(250, 63)),
    EngineTrial("body.closed", 0.9, by = 6, load = 0, output = EngineVoice.body)(levelDb),
    EngineTrial("body.rings.0.share", 5, by = 5, output = EngineVoice.body)(over(31.5, 125)),
    EngineTrial("attack", 0.003, by = -3)(over(1000, 125)),
    EngineTrial("hum", 4, by = 3, rpm = 850, load = 0)(samples => toneDb(samples, 28.33) - octaveDb(samples, 500)),
    EngineTrial("unevenness", 0.2, by = 5, base = even)(turn(3000)),
    EngineTrial("stumble", 0.5, by = 5, base = even, rpm = 850, load = 0)(turn(850)),
    EngineTrial("wander", 0.03, by = 5, base = even)(turn(3000)),
    EngineTrial("idleLiftDb", 21.04, by = 5, rpm = 850, load = 0)(levelDb),
    EngineTrial("cruiseRpm", 6000, by = 2)(levelDb),
  )) test(s"${trial.name} does what its name says") {
    def of(sound: EngineSound): Double = trial.measure(engine(sound, trial.rpm, trial.load)(trial.output))
    val (before, after) = (of(trial.base), of(trial.base.withNumber(trial.name, trial.value)))
    info(f"$before%.1f, then $after%.1f")
    assert(if (trial.by > 0) after > before + trial.by else after < before + trial.by)
  }

  test("a pipe that is not heard is no source and no sound, and leaves the others as they were") {
    val sound = EngineSound.four.copy(intake = DuctSound.none, block = BlockSound.none, body = BodySound.none)
    val (alone, all) = (engine(sound, 3000, load = 1), engine(EngineSound.four, 3000, load = 1))
    assert(alone(EngineVoice.intake).forall(_ == 0) && alone(EngineVoice.block).forall(_ == 0) && alone(EngineVoice.body).forall(_ == 0) && sound.bodyPlaces(CarSources.wheels(0)).isEmpty && levelDb(alone(EngineVoice.exhaust)) > 80)
    assert(Math.abs(levelDb(alone(EngineVoice.exhaust)) - levelDb(all(EngineVoice.exhaust))) < 0.1)
    val places = sound.places(bonnet = CarSources.wheels(0), exhaustEnd = CarSources.wheels(2))
    assert(places.map(place => (place.output, place.at)) == ArraySeq((EngineVoice.exhaust, CarSources.wheels(2))))
  }

  test("an engine that stands is silent, one told nonsense is not louder than its limit and not deaf after it") {
    assert(engine(EngineSound.four, rpm = 0, load = 1).forall(_.forall(_ == 0)))
    val voice = new EngineVoice
    val nonsense = Seq(Double.NaN, Double.PositiveInfinity, Double.NegativeInfinity, -1.0, 1e300)
    val samples = play(voice, seconds = 4) { time =>
      val wrong = nonsense((time * 90).toInt.abs % nonsense.size)
      val isWrong = time < 2
      voice.rpm = if (isWrong && (time * 7).toInt % 2 == 0) wrong else 3000
      voice.throttle = if (isWrong) wrong else 1
      voice.load = if (isWrong) wrong else 1
      if (isWrong) voice.fired(cylinder = 1, share = wrong)
    }
    assert(samples.forall(_.forall(_.isFinite)))
    val settled = samples(EngineVoice.exhaust).drop(3 * 48000)
    assert(Math.abs(levelDb(settled) - levelDb(exhaust(EngineSound.four))) < 0.5)
  }

  test("two engines of one sound and unlike seeds are two; an engine beside another sounds as alone, to the bit") {
    def one(seed: Long): Array[Float] = engine(EngineSound.eight, 2500, load = 1, seed = seed)(EngineVoice.exhaust)
    val (a, b) = (one(seed = 0), one(seed = 1))
    assert(unlikeness(a.zip(b).flatMap((x, y) => Array(x, y)), 1.0 / 48000) > 0.1)

    val voices = Seq(EngineSound.four, EngineSound.six, EngineSound.diesel).zipWithIndex.map((sound, i) => new EngineVoice(sound, seed = i))
    val alone = Seq(EngineSound.four, EngineSound.six, EngineSound.diesel).zipWithIndex.map((sound, i) => engine(sound, 1500 + 700 * i, load = 1, seconds = 0.5, seed = i))
    val blocks = voices.map(voice => new me.kright.prostor.sound.SoundBlock(voice.controls, voice.outputs))
    val beside = Array.fill(3)(Array.newBuilder[Float])
    for ((voice, i) <- voices.zipWithIndex) {
      voice.rpm = 1500 + 700 * i
      voice.throttle = 1
      voice.load = 1
      voice.write(blocks(i).from)
      voice.write(blocks(i).to)
    }
    for (_ <- 0 until 187; i <- voices.indices) {
      blocks(i).pascals.foreach(java.util.Arrays.fill(_, 0f))
      voices(i).render(blocks(i))
      beside(i) ++= blocks(i).pascals(EngineVoice.exhaust)
    }
    for (i <- voices.indices) assert(java.util.Arrays.equals(beside(i).result().takeRight(20_000), alone(i)(EngineVoice.exhaust).takeRight(20_000)))
  }

  test("a cylinder that never burns is heard at half of a turn, and as weaker; when nobody tells its firings any more, all burn again") {
    val voice = new EngineVoice(even)
    var told = 0L
    def heard(isTold: Boolean): Array[Float] = play(voice, seconds = 2) { time =>
      voice.rpm = 3000
      voice.throttle = 1
      voice.load = 1
      // 25 rounds a second, each cylinder once
      val due = ((time + 1) * 25).toLong
      if (isTold && told != due) {
        told = due
        for (cylinder <- 0 until 4) voice.fired(cylinder, share = if (cylinder == 2) 0 else 1)
      }
    }(EngineVoice.exhaust)
    val (sick, well) = (heard(isTold = true), heard(isTold = false))
    assert(toneDb(sick, 25) > toneDb(well, 25) + 30 && toneDb(sick, 75) > toneDb(sick, 100) - 20)
    assert(levelDb(sick) < levelDb(well) - 0.5)
  }
}


/** What is heard by the same engine, before and after one of its numbers is another.
 *
 * @param by at least so much more, or less if it is negative */
private final case class EngineTrial(name: String, value: Double, by: Double, base: EngineSound = EngineSound.four, rpm: Double = 3000, load: Double = 1, output: Int = EngineVoice.exhaust)(val measure: Array[Float] => Double)

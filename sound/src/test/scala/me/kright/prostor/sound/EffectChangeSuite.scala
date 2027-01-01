package me.kright.prostor.sound

import me.kright.prostor.sound.Equalizer as BusEqualizer
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

/** by a tone of 300 Hz, a tenth of the full output, on the bus `flat` */
class EffectChangeSuite extends AnyFunSuite {
  private val hertz = 300.0

  private def recorded(frames: Int = 90)(frame: (SoundWorld, Int) => Unit): SoundRecording = {
    val sound = new SoundWorld
    sound.playFlat(tone(hertz), gain = 0.2, isLooped = true)
    SoundRecording.of(sound, frames, dt = 1.0 / 60) { (i, dt) =>
      frame(sound, i)
      sound.next(dt, still)
    }
  }

  private def changed(from: SoundEffect*)(to: SoundEffect*): SoundRecording = recorded() { (sound, i) =>
    if (i == 0) sound.flat.effects = from.to(ArraySeq)
    if (i == 45) sound.flat.effects = to.to(ArraySeq)
  }

  /** of pieces of 10 ms, three rounds of the tone, from 0.7 s on */
  private def spreadDb(heard: SoundRecording, until: Double = 1.4): Double = {
    val levels = for (k <- 0 until ((until - 0.7) * 100).toInt) yield heard.levelDb(0.7 + k * 0.01, 0.71 + k * 0.01)
    levels.max - levels.min
  }

  private def assertSmooth(heard: SoundRecording): Unit = {
    val worst = roughness(heard.left, hertz, from = 0.1)
    info(f"$worst%.2f of the tone")
    assert(worst < 2.5)
  }

  private def loud(): Compressor = new Compressor(fromDb = -30, ratio = 3, byDb = 12)

  test("one effect in place of another of the same strength changes no sample: both get the same") {
    val (one, other) = (new GainEffect(2), new GainEffect(2))
    val heard = changed(one)(other)
    val alone = changed(one)(one)
    assert(heard.left.zip(alone.left).forall((a, b) => Math.abs(a - b) < 1e-6) && (other.before.nn eq one))
  }

  test("a compressor with 12 dB of make-up in place of its like, alone or behind an equalizer, keeps the level within 0.1 dB") {
    for (to <- Seq(Seq(loud()), Seq(new BusEqualizer(highDb = -9), loud()))) {
      val heard = changed(loud())(to*)
      info(f"${spreadDb(heard)}%.3f dB")
      assert(spreadDb(heard) < 0.1)
      assertSmooth(heard)
    }
  }

  test("a knob that is turned in each frame, a new chain each time, neither lifts the level nor clicks, and the last chain is the one that stays") {
    def chain(db: Double): ArraySeq[SoundEffect] = ArraySeq(new BusEqualizer(lowDb = 0, highDb = db), loud())
    val heard = recorded() { (sound, i) =>
      if (i == 0) sound.flat.effects = chain(0)
      if (i >= 45 && i < 65) sound.flat.effects = chain(-0.5 * (i - 44))
      if (i == 65) sound.flat.effects = ArraySeq(new GainEffect(0.5))
    }
    info(f"${spreadDb(heard, until = 1.08)}%.3f dB")
    assert(spreadDb(heard, until = 1.08) < 0.1)
    assertSmooth(heard)
    assert(Math.abs(heard.levelDb(1.2) + 29.03) < 0.05, heard.levelDb(1.2))
  }

  test("of a longer list only what differs is replaced: what stands before and after goes on, and an effect told again while it leaves comes back") {
    val (first, last) = (new LowPass(2000), new LowPass(3000))
    val (one, other) = (new GainEffect(2), new GainEffect(2))
    val heard = recorded() { (sound, i) =>
      if (i == 0) sound.flat.effects = ArraySeq(first, one, last)
      if (i == 45) sound.flat.effects = ArraySeq(first, other, last)
      if (i == 46) sound.flat.effects = ArraySeq(first, one, last)
    }
    val alone = changed(new LowPass(2000), new GainEffect(2), new LowPass(3000))(new LowPass(2000), new GainEffect(2), new LowPass(3000))
    assert(spreadDb(heard) < 0.05 && (one.before.nn eq other) && (other.before.nn eq one))
    assert(Math.abs(heard.levelDb(1) - alone.levelDb(1)) < 0.01)
  }

  test("a new order does not click, and is then as if it had been there from the start") {
    def order(isBack: Boolean): Seq[SoundEffect] = {
      val both = Seq(loud(), new BusEqualizer(lowDb = 9))
      if (isBack) both.reverse else both
    }
    val effects = order(isBack = false)
    val heard = changed(effects*)(effects.reverse*)
    assertSmooth(heard)
    val (before, after) = (changed(effects*)(effects*).levelDb(1.2), changed(order(isBack = true)*)(order(isBack = true)*).levelDb(1.2))
    assert(Math.abs(before - after) > 0.5 && Math.abs(heard.levelDb(1.2) - after) < 0.02)
  }

  test("what is replaced while nothing sounds is heard whole from the first sample") {
    val sound = new SoundWorld
    val knock = tone(hertz, seconds = 0.1)
    sound.flat.effects = ArraySeq(new GainEffect(3))
    val heard = SoundRecording.of(sound, frames = 240, dt = 1.0 / 60) { (i, dt) =>
      if (i == 0 || i == 200) sound.playFlat(knock, gain = 0.1)
      if (i == 180) sound.flat.effects = ArraySeq(new GainEffect(1))
      if (i == 181) sound.flat.effects = ArraySeq(new GainEffect(2))
      sound.next(dt, still)
    }
    val begun = heard.left.indexWhere(it => Math.abs(it) > 0, 48_000 * 3)
    val expected = knock.left.take(1000).map(it => 0.2f * it)
    assert(heard.left.slice(begun, begun + 900).zip(expected.drop(1)).forall((a, b) => Math.abs(a - b) < 1e-5))
  }
}

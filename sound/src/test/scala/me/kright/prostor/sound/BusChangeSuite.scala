package me.kright.prostor.sound

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

/** by a tone of 300 Hz that plays on a bus which goes elsewhere or is closed */
class BusChangeSuite extends AnyFunSuite {
  private val hertz = 300.0

  private def recorded(frames: Int = 90, isPaused: Int => Boolean = _ => false)(prepare: SoundWorld => Int => Unit): SoundRecording = {
    val sound = new SoundWorld
    val frame = prepare(sound)
    SoundRecording.of(sound, frames, dt = 1.0 / 60) { (i, dt) =>
      frame(i)
      sound.next(if (isPaused(i)) 0 else dt, still)
    }
  }

  private def play(sound: SoundWorld, bus: SoundBus): FlatSound = sound.playFlat(tone(hertz), bus, gain = 0.2, isLooped = true)

  private val plain = recorded() { sound =>
    play(sound, sound.flat)
    _ => ()
  }

  private def assertAlike(one: SoundRecording, other: SoundRecording, from: Double = 0): Unit = {
    val apart = Iterator.range((from * SoundBlock.rate).toInt, one.left.length).map(i => Math.abs(one.left(i) - other.left(i))).max
    assert(apart < 1e-6, s"$apart apart")
  }

  private def assertSmooth(heard: SoundRecording): Unit = {
    val worst = Math.max(roughness(heard.left, hertz, from = 0.1), roughness(heard.right, hertz, from = 0.1))
    info(f"$worst%.2f of the tone")
    assert(worst < 2.5)
  }

  test("a bus that goes into another is heard as before if that changes nothing, and else crossfaded") {
    def turned(gain: Double): SoundRecording = recorded() { sound =>
      val (one, other, played) = (new SoundBus("one", sound.flat), new SoundBus("other", sound.master), new SoundBus("played", sound.flat))
      one.gain = gain
      play(sound, played)
      i => {
        if (i == 30) played.parent = one
        if (i == 31) played.parent = other
        if (i == 60) played.parent = sound.flat
        if (i == 60) assert(played.parent == sound.flat)
      }
    }
    assertAlike(turned(gain = 1), plain)
    assertSmooth(turned(gain = 3))
    assertAlike(turned(gain = 3), plain, from = 1.1)
  }

  test("a ring is refused in words, and so is a bus of another world, one that is closed, and to put `master` into one") {
    val sound = new SoundWorld
    val cars = new SoundBus("cars", sound.outside)
    val tyres = new SoundBus("tyres", cars)
    val squeal = new SoundBus("squeal", tyres)
    val closed = new SoundBus("closed", sound.outside)
    closed.close()
    def refusal(action: => Unit): String = intercept[IllegalArgumentException](action).getMessage.nn
    assert(refusal(cars.parent = squeal).contains("squeal goes into cars already, so cars cannot go into squeal"))
    assert(refusal(cars.parent = cars).contains("cars cannot go into itself"))
    assert(refusal(cars.parent = (new SoundWorld).outside).contains("a bus of this world"))
    assert(refusal(sound.master.parent = cars).contains("master is the last before the output"))
    assert(Seq[() => Unit](() => cars.parent = closed, () => closed.parent = cars, () => new SoundBus("late", closed), () => sound.echoBus = closed, () => closed.effects = ArraySeq.empty,
      () => sound.playFlat(tone(hertz), closed), () => sound.play(tone(hertz), Pga3dPoint(0, 0, 5), 80, bus = closed)).forall(it => refusal(it()).contains("the bus closed is closed")))
    assert(Seq(sound.master, sound.outside, sound.flat).forall(it => refusal(it.close()).contains(s"${it.name} is there as long as its world")))
    assert(cars.parent == sound.outside && sound.echoBus == sound.outside)
  }

  test("two buses, one through the other, turn about in one frame without a click, and end as told") {
    val heard = recorded() { sound =>
      val one = new SoundBus("one", sound.flat)
      val other = new SoundBus("other", one)
      one.gain = 0.5
      play(sound, other)
      i => if (i == 30) {
        other.parent = sound.flat
        one.parent = other
      } else if (i == 60) {
        one.parent = sound.flat
        other.parent = one
      }
    }
    assertSmooth(heard)
    val halfDb = 20 * Math.log10(0.5)
    assert(Math.abs(heard.levelDb(0.7, 0.95) - plain.levelDb(0.7, 0.95)) < 0.01 && Math.abs(heard.levelDb(1.2) - plain.levelDb(1.2) - halfDb) < 0.01)
  }

  test("what plays into a bus that is closed goes on into its parent without a click, with the buses that went into it, and is then the same as if there had been none") {
    val heard = recorded() { sound =>
      val group = new SoundBus("group", sound.flat)
      val played = new SoundBus("played", group)
      group.effects = ArraySeq(new GainEffect(0.5))
      group.gain = 0.7
      played.gain = 0.5
      play(sound, played)
      i => {
        if (i == 30) group.close()
        if (i == 30) assert(group.isClosed && played.parent == sound.flat)
        if (i == 60) played.close()
        if (i == 89) assert(sound.master.all.living.map(_.name) == Seq("master", "outside", "flat") && !sound.report.contains("played"))
      }
    }
    assertSmooth(heard)
    assertAlike(heard, plain, from = 1.2)
  }

  test("a thing in the world, its echoes and the bus of the echoes go on when all their buses are closed at once, in a pause too") {
    for (pause <- Seq(0, 20)) {
      def drive(isClosed: Boolean): SoundRecording = recorded(frames = 120, isPaused = i => i > 30 && i <= 30 + pause) { sound =>
        sound.fullScaleDb = 110
        sound.space = new WallSpace
        val cars = new SoundBus("cars", sound.outside)
        val walls = new SoundBus("walls", cars)
        sound.play(tone(hertz), Pga3dPoint(3, 0, 4), levelDb = 100, isLooped = true, bus = cars)
        sound.echoBus = walls
        cars.gain = 0.5
        i => {
          if (i == 30 && !isClosed) cars.gain = 1
          if (i == 30 && isClosed) {
            sound.echoBus = cars
            walls.close()
            cars.close()
            assert(sound.echoBus == sound.outside)
          }
          if (i == 60) assert(sound.master.all.living.size == (if (isClosed) 3 else 5))
        }
      }
      val heard = drive(isClosed = true)
      assertSmooth(heard)
      assertAlike(heard, drive(isClosed = false), from = 0.8)
    }
  }

  test("a hundred buses one after another, each with an effect and a sound that goes on, and names that are used again") {
    val heard = recorded(frames = 330) { sound =>
      var bus = new SoundBus("mine", sound.flat)
      play(sound, bus)
      i => if (i % 3 == 0) {
        val last = bus
        last.close()
        bus = new SoundBus("mine", sound.flat)
        bus.effects = ArraySeq(new GainEffect(2))
        last.close()
        assert(sound.master.all.living.size < 10)
        if (i == 327) assert(sound.report.linesIterator.count(_.startsWith("bus mine")) == 1)
      }
    }
    assertSmooth(heard)
  }

  test("a bus in the place of one that is gone begins anew: its volume at once, its effects, its meter") {
    val heard = recorded() { sound =>
      val old = new SoundBus("old", sound.flat)
      old.gain = 0
      old.effects = ArraySeq(new GainEffect(3))
      val first = play(sound, old)
      i => {
        if (i == 20) old.close()
        if (i == 40) first.stop()
        if (i == 60) {
          val late = new SoundBus("late", sound.flat)
          assert(late.index == old.index)
          late.gain = 0.25
          play(sound, late)
        }
        if (i == 62) assert(sound.mixer.nn.buses(old.index).peak < 0.026)
      }
    }
    val begun = heard.left.indexWhere(it => Math.abs(it) > 0, 47_000)
    assert(Iterator.range(0, 5000).forall(i => Math.abs(heard.left(begun + i) - 0.25 * 0.1 * Math.sin(2 * Math.PI * hertz * (i + 1) / SoundBlock.rate)) < 1e-4))
  }

  test("32 buses are the most, closed ones count until they are gone, and without a mixer that is the next frame") {
    val sound = new SoundWorld
    val buses = for (i <- 0 until 29) yield new SoundBus(s"bus$i", sound.outside)
    assert(intercept[IllegalArgumentException](new SoundBus("more", sound.outside)).getMessage.contains("32 buses at most, and more is one more"))
    buses(7).close()
    sound.next(1.0 / 60, still)
    assert(new SoundBus("more", sound.outside).index == buses(7).index)
  }
}

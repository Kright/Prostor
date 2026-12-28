package me.kright.prostor.voices

import me.kright.prostor.sound.SoundBlock
import me.kright.prostor.voices.VoiceLab.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.mutable.ArrayBuffer

class MachineChangeSuite extends AnyFunSuite {
  test("of sixty values in a second two machines run at most, those that were overtaken never do, and the last is what is left") {
    val ran = ArrayBuffer[Int]()
    def machine(number: Int): StepMachine = new StepMachine(number, ran)
    val change = new MachineChange(machine(0), outputs = 1)
    val block = new SoundBlock(1, 1)
    val at = for (i <- 0 until 240) yield {
      if (i < 180 && i % 3 == 0) change.asked = machine(1 + i / 3)
      ran.clear()
      java.util.Arrays.fill(block.pascals(0), 0f)
      change.render(block)
      (ran.toSeq, block.pascals(0).last)
    }
    assert(at.forall(_._1.size <= 2) && at.last == (Seq(60), 60f))
    assert(at.flatMap(_._1).distinct.size < 30)
    val samples = at.map(_._2)
    assert(samples.zip(samples.tail).forall((one, next) => next >= one), "from one to the next without a way back")
  }

  /** the corners of a second in which a sound changes sixty times are as those of before and after */
  private def assertNoClick(name: String, samples: Array[Float], changes: (Double, Double)): Unit = {
    val all = corners(samples)
    val (within, beside) = all.zipWithIndex.partition((_, i) => i / 100.0 >= changes._1 && i / 100.0 < changes._2)
    info(f"$name: ${within.map(_._1).max / beside.map(_._1).max}%.2f")
    assert(within.map(_._1).max < 1.5 * beside.map(_._1).max, name)
  }

  test("a slider that is dragged, and another engine altogether, do not click") {
    for ((name, change) <- Seq[(String, Double => EngineSound)](
      "silencer" -> (time => EngineSound.four.withNumber("exhaust.silencer", 2200 + 300 * time)),
      "a ring" -> (time => EngineSound.four.withNumber("exhaust.rings.2.hertz", 330 + 60 * time)),
      "six" -> (time => if ((time * 4).toInt % 2 == 0) EngineSound.four else EngineSound.six))) {
      val voice = new EngineVoice
      voice.rpm = 2500
      voice.load = 1
      voice.throttle = 1
      val samples = play(voice, seconds = 3)(time => if (time >= 1 && time < 2) voice.sound = change(time - 1))
      assertNoClick(name, samples(EngineVoice.exhaust), (1.0, 2.1))
    }
    val tyre = new TyreVoice(seed = 1)
    tyre.rolling = 15
    tyre.slip = 4
    assertNoClick("a tyre", play(tyre, seconds = 3)(time => if (time >= 1 && time < 2) tyre.sound = TyreSound(squealHertz = 1300 + 200 * (time - 1))).head, (1.0, 2.1))
    val wind = new WindVoice
    wind.speed = 40
    assertNoClick("the wind", play(wind, seconds = 3)(time => if (time >= 1 && time < 2) wind.sound = WindSound(buffeting = 0.55 + time - 1)).head, (1.0, 2.1))
    val gears = new GearVoice
    gears.rpm = 3000
    gears.load = 1
    gears.gear = 3
    assertNoClick("gears", play(gears, seconds = 3)(time => if (time >= 1 && time < 2) gears.sound = GearSound(axle = GearPair(10 + 4 * (time - 1), 39))).head, (1.0, 2.1))
    val propeller = new PropellerVoice
    propeller.rpm = 2000
    propeller.load = 1
    assertNoClick("a propeller", play(propeller, seconds = 3)(time => if (time >= 1 && time < 2) propeller.sound = PropellerSound(radius = 1.4 + 0.1 * (time - 1))).head, (1.0, 2.1))
  }

  test("what is taken while it plays is what it would have been from the beginning, and is told back") {
    val voice = new EngineVoice
    voice.rpm = 2500
    voice.load = 1
    voice.throttle = 1
    voice.sound = EngineSound.eight
    assert(voice.sound == EngineSound.eight)
    val (changed, begun) = (play(voice, seconds = 2)(_ => ()), engine(EngineSound.eight, 2500, load = 1))
    for ((one, other) <- changed.zip(begun)) assert(Math.abs(levelDb(one) - levelDb(other)) < 0.3)
  }
}

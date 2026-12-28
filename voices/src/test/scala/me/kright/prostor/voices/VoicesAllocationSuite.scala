package me.kright.prostor.voices

import me.kright.prostor.sound.{SoundBlock, SoundVoice}
import me.kright.prostor.vulkan.struct.ThreadAllocations
import org.scalatest.funsuite.AnyFunSuite

class VoicesAllocationSuite extends AnyFunSuite {
  /** @param change something of it, by the number of the block */
  private def garbage(voice: SoundVoice)(change: Int => Unit): Long = {
    val block = new SoundBlock(voice.controls, voice.outputs)
    def run(): Long = {
      val before = ThreadAllocations.total()
      var i = 0
      while (i < 500) {
        change(i)
        voice.write(block.to)
        voice.render(block)
        i += 1
      }
      ThreadAllocations.total() - before
    }
    for (_ <- 0 until 20) run()
    Seq.fill(5)(run()).min
  }

  test("no voice leaves garbage while it plays, and neither do the firings that are told") {
    val engine = new EngineVoice(EngineSound.diesel)
    val tyre = new TyreVoice(seed = 1)
    val wind = new WindVoice
    val propeller = new PropellerVoice
    val gears = new GearVoice
    assert(garbage(engine) { i =>
      engine.rpm = 1000 + 5 * i
      engine.load = 1
      engine.throttle = 1
      engine.fired(i % 4, share = 0.9)
    } == 0)
    assert(garbage(tyre) { i =>
      tyre.rolling = 0.05 * i
      tyre.slip = 0.01 * i
      tyre.road = if (i % 50 < 25) RoadSound.gravel else RoadSound.setts
    } == 0)
    assert(garbage(gears) { i =>
      gears.rpm = 5 * i
      gears.load = 0.7
      gears.gear = 1 + i / 100
    } == 0)
    assert(garbage(wind)(i => wind.speed = 0.1 * i) == 0)
    assert(garbage(propeller) { i =>
      propeller.rpm = 4 * i
      propeller.load = 1
    } == 0)
  }
}

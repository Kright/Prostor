package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.*
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.model.Placement
import me.kright.prostor.sound.*
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Using

/** The bounds are wide, for the machine may be busy; what was measured is in DESIGN.md. */
class AcousticSpeedSuite extends AnyFunSuite {
  private def median(count: Int)(body: Int => Unit): Double = {
    val times = Array.tabulate(count) { i =>
      val from = System.nanoTime()
      body(i)
      (System.nanoTime() - from) / 1000.0
    }
    times.drop(count / 2).sorted.apply(count / 4)
  }

  /** µs a block, the frame of the loop in it */
  private def price(heard: Int, space: SoundSpace, isRecorded: Boolean = false): Double = {
    val sound = new SoundWorld
    sound.space = space
    sound.settings = SoundSettings(heard = heard)
    val clip = SoundClip.of(1)(t => 0.3 * Math.sin(700 * t) + 0.3 * Math.sin(5000 * t))
    val sources = Array.tabulate(heard)(i => sound.play(clip, Pga3dPoint(i, 1.7, 5), levelDb = 80, isLooped = true))
    val mixer = new MixerByHand(sound, isRecorded)
    median(6000) { i =>
      for (k <- sources.indices) sources(k).place = Pga3dPoint(k + 10 * Math.sin(i * 0.003), 1.7, 5)
      mixer.frame(ears, blocks = 3)
    } / 3
  }

  private val ears = Pga3dTranslator.addVector(Pga3dVector(0, 1.7, 0)).toMotor

  for ((heard, quality) <- Seq((16, AcousticQuality.Light), (32, AcousticQuality.Light), (48, AcousticQuality.Light), (16, AcousticQuality.Usual), (32, AcousticQuality.Usual), (48, AcousticQuality.Finest)))
    test(s"$heard sources that move, by the head of $quality, are a small part of a block, in a town too") {
      Using.resource(new AcousticWorld(quality, Ears.Headphones)) { acoustics =>
        val (plain, us) = (price(heard, TwoSpeakers), price(heard, acoustics))
        info(f"$us%.0f µs a block, ${100 * us / 5333}%.1f %% of a core; two speakers $plain%.0f µs, so ${(us - plain) / heard}%.1f µs a sound for the head")
        acoustics.add(Built.town)
        for (i <- 0 until 16) acoustics.addMoving(Pga3dAABB(Pga3dPoint(i * 3, 0, 3), Pga3dPoint(i * 3 + 2, 1.5, 4)), AcousticMaterial.steel)
        val walled = price(heard, acoustics)
        info(f"in a town $walled%.0f µs a block, ${100 * walled / 5333}%.1f %% of a core")
        assert(walled < 4000)
      }
      Using.resource(new AcousticWorld(quality, Ears.Headphones)) { acoustics =>
        acoustics.add(Built.box("hall", Built.absorbing(0.05, 0.3), Pga3dPoint(-80, 0, -20), Pga3dPoint(80, 15, 30)))
        val hall = price(heard, acoustics)
        info(f"in a hall that rings for longer than a response $hall%.0f µs a block, ${100 * hall / 5333}%.1f %% of a core")
        assert(hall < 4000)
      }
    }

  test("the thread of the rays needs a small part of a core in a town") {
    for ((heard, quality) <- Seq((16, AcousticQuality.Light), (32, AcousticQuality.Usual), (48, AcousticQuality.Finest))) Using.resource(new PhononContext) { context =>
      Using.resource(new Walls(context)) { walls =>
        val from = System.nanoTime()
        walls.add(Built.town, Placement.id)
        val made = (System.nanoTime() - from) / 1e6
        walls.applyChanges()
        val tracer = new ShadowTracer(context, walls)
        val shadows = median(300)(k => for (i <- 0 until heard) tracer.trace(0, 1.7, 0, i - 16 + k * 0.01, 1, 20 - i, radius = 0.3))
        val alone = shadows / heard
        for (i <- 0 until 32) walls.add(Pga3dAABB(Pga3dPoint(i, 0, 5), Pga3dPoint(i + 0.5, 1.5, 6)), AcousticMaterial.steel, "box")
        val withBoxes = median(300)(k => for (i <- 0 until heard) tracer.trace(0, 1.7, 0, i - 16 + k * 0.01, 1, 20 - i, radius = 0.3))
        Using.resource(new PhononSimulator(context, walls, quality)) { simulator =>
          val run = median(60) { k =>
            for (i <- 0 until quality.places) simulator.place(i, isUsed = true, 3 * i + 1 + k * 0.05, 1, 10)
            simulator.run(k * 0.05, 1.7, 0)
          }
          info(f"$quality: ${Built.town.triangles} triangles are taken in $made%.0f ms; a shadow $alone%.1f µs, with 32 boxes ${withBoxes / heard}%.1f; echoes ${run / 1000}%.1f ms; ${withBoxes / 20000 * 100 + run / 150000 * 100}%.1f %% of a core")
          assert(run < 100_000)
        }
      }
    }
  }

  test("a head is made in some milliseconds") {
    val ms = Seq.fill(5) {
      val from = System.nanoTime()
      new AcousticWorld(AcousticQuality.Usual, Ears.Headphones).close()
      (System.nanoTime() - from) / 1e6
    }
    info(ms.map(one => f"$one%.0f").mkString("ms, closed too: ", ", ", ""))
    assert(ms.min < 1000)
  }
}

package me.kright.prostor.sound

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.sound.Tones.*
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

/** The bounds are wide, for the machine may be busy; what was measured is in DESIGN.md. */
class SoundSpeedSuite extends AnyFunSuite {
  private def median(count: Int)(body: Int => Unit): Double = {
    val times = Array.tabulate(count) { i =>
      val from = System.nanoTime()
      body(i)
      (System.nanoTime() - from) / 1000.0
    }
    times.drop(count / 2).sorted.apply(count / 4)
  }

  test("10 000 sources that move are ranked within a frame") {
    val sound = new SoundWorld
    val clip = tone(500)
    val sources = Array.tabulate(10_000)(i => sound.play(clip, Pga3dPoint(i % 100, 0, i / 100), levelDb = 60 + i % 40, isLooped = true))
    val moved = Array.tabulate(2, sources.length)((k, i) => sources(i).place + me.kright.gametools.pga3d.Pga3dVector(0.1 * k, 0, 0))
    sound.attach(isRecorded = true)
    val us = median(2000) { i =>
      for (k <- sources.indices) sources(k).place = moved(i % 2)(k)
      sound.next(1.0 / 60, still)
    }
    info(f"$us%.0f µs a frame, their places set in it too")
    assert(us < 2000)
  }

  for (heard <- Seq(16, 32, 48); directivity <- Seq(Directivity.none, Directivity.pipe)) test(s"$heard sources that move${if (directivity.isNone) "" else " and are loud on one side"} are mixed in a small part of a block") {
    val sound = new SoundWorld
    sound.settings = SoundSettings(heard = heard)
    val clip = SoundClip.of(1)(t => 0.3 * Math.sin(700 * t) + 0.3 * Math.sin(5000 * t))
    val sources = Array.tabulate(heard)(i => sound.play(clip, Pga3dPoint(i, 0, 5), levelDb = 80, isLooped = true))
    for (source <- sources) source.directivity = directivity
    val (tables, mixer) = sound.attach(isRecorded = true)
    val out = new Array[Float](2 * SoundBlock.frames)
    val us = median(20_000) { i =>
      if (i % 3 == 0) {
        tables.recorded = i * SoundBlock.seconds
        for (k <- sources.indices) sources(k).place = Pga3dPoint(k + 10 * Math.sin(i * 0.001), 0, 5)
        sound.next(3 * SoundBlock.seconds, still)
      }
      mixer.mix((i + 1) * SoundBlock.seconds, out)
    }
    info(f"$us%.0f µs a block, ${100 * us / 5333}%.1f %% of a core")
    assert(us < 2000)
  }

  for ((name, brick) <- Seq[(String, Int => () => Double)](
    "silencers" -> { i => val it = new Silencer(1000 + 300 * i); () => it.next(0.5) },
    "resonators" -> { i => val it = new Resonator(200 + 90 * i, 1); () => it.next(0.5) },
    "noises" -> { i => val it = new NoiseBand(200 + 90 * i, 1, seed = i); () => it.next() },
    "trains of four pushes" -> { i => val it = PulseTrain.even(ArraySeq(1.0, 0.8, 1.1, 0.9), seed = i); () => it.next(0.0005) })) test(s"ten $name are asked in a small part of a block") {
    val bricks = Array.tabulate(10)(brick)
    var sum = 0.0
    val us = median(20_000) { _ =>
      for (_ <- 0 until SoundBlock.frames; k <- bricks.indices) sum += bricks(k)()
    }
    info(f"$us%.0f µs a block, ${100 * us / 5333}%.1f %% of a core")
    assert(us < 1000 && sum.isFinite)
  }
}

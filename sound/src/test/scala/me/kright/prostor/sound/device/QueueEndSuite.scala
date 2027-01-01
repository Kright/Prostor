package me.kright.prostor.sound.device

import me.kright.prostor.sound.SoundBlock
import org.scalatest.funsuite.AnyFunSuite

class QueueEndSuite extends AnyFunSuite {
  private val frames = SoundBlock.frames

  /** a tone in both ears, the right one a quarter ahead */
  private def block(hertz: Double, number: Int, height: Double = 0.3): Array[Float] = Array.tabulate(2 * frames) { i =>
    (height * Math.sin(2 * Math.PI * hertz * (number * frames + i / 2) / SoundBlock.rate + (i % 2) * Math.PI / 2)).toFloat
  }

  /** the furthest that three samples of an ear bend, over what the tone does */
  private def bend(samples: Array[Float], hertz: Double, height: Double = 0.3): Double = {
    val most = Iterator.range(2, samples.length - 2).map(i => Math.abs(samples(i - 2).toDouble - 2 * samples(i) + samples(i + 2))).max
    most / (height * Math.pow(2 * Math.PI * hertz / SoundBlock.rate, 2))
  }

  test("a tone that the queue breaks off falls to silence and rises again without a step, in each ear") {
    for (hertz <- Seq(100.0, 440.0, 1000.0); number <- 0 until 7) {
      val (last, next) = (block(hertz, number), block(hertz, number + 1))
      val (end, rising) = (new Array[Float](2 * frames), new Array[Float](2 * frames))
      QueueEnd.after(last, end)
      QueueEnd.rising(next, rising)
      val broken = last ++ end ++ new Array[Float](100) ++ rising ++ block(hertz, number + 2)
      val cut = last ++ new Array[Float](100) ++ next
      assert(end.last == 0 && end(end.length - 2) == 0)
      assert(bend(broken, hertz) < 3 && bend(broken, hertz) < 0.3 * bend(cut, hertz), s"$hertz Hz, block $number: ${bend(broken, hertz)}, cut off ${bend(cut, hertz)}")
    }
  }

  test("the end of a loud sound does not go over the ceiling of the limiter") {
    val end = new Array[Float](2 * frames)
    for (number <- 0 until 20) {
      QueueEnd.after(block(333, number, height = 0.89), end)
      assert(end.forall(sample => Math.abs(sample) <= 0.8912509f))
    }
  }
}

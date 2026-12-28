package me.kright.prostor.sound

import me.kright.prostor.sound.mixing.Limiter
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Random

class LimiterSuite extends AnyFunSuite {
  private def limited(left: Array[Float], right: Array[Float]): (Array[Float], Array[Float]) = {
    val limiter = new Limiter
    val both = Array(left.clone, right.clone)
    for (from <- 0 until left.length by SoundBlock.frames) {
      val pieces = both.map(_.slice(from, from + SoundBlock.frames))
      limiter.process(pieces(0), pieces(1))
      for (ear <- 0 until 2) System.arraycopy(pieces(ear), 0, both(ear), from, SoundBlock.frames)
    }
    (both(0), both(1))
  }

  test("nothing is above the ceiling, whatever comes: noise, steps, single peaks a thousand times too high") {
    val random = new Random(1)
    val length = 400 * SoundBlock.frames
    val sounds = Vector[Int => Double](
      _ => 4 * random.nextGaussian(),
      i => if (i / 1000 % 2 == 0) 3 else -0.1,
      i => if (random.nextInt(500) == 0) 1000 * random.nextGaussian() else 0.5 * Math.sin(0.02 * i),
      i => 1.5 * Math.sin(0.1 * i) * Math.min(1, i / 48000.0),
    )
    for (sound <- sounds) {
      val (left, right) = limited(Array.tabulate(length)(sound(_).toFloat), Array.tabulate(length)(sound(_).toFloat))
      assert((left ++ right).map(Math.abs(_)).max <= Limiter.ceiling)
      assert(left.map(Math.abs(_)).max > 0.3)
    }
  }

  test("what is below comes out as it is, 143 samples later, also long after a peak") {
    val in = Array.tabulate(1000 * SoundBlock.frames)(i => if (i == 1000) 5f else (0.8 * Math.sin(0.03 * i)).toFloat)
    val (out, _) = limited(in, in)

    assert((0 until 700).forall(i => out(i + 143) == in(i)))
    assert((150_000 until 200_000).forall(i => out(i + 143) == in(i)))
  }

  test("it is quieter before a peak comes, by a slope and not by a step") {
    val in = Array.tabulate(20 * SoundBlock.frames)(i => if (i >= 1000) 2f else 0.8f)
    val (out, _) = limited(in, in)
    val steps = out.indices.drop(200).take(1000).map(i => out(i) - out(i - 1))

    assert(steps.min > -0.005)
    // the peak itself
    assert(steps.max > 0.4 && out(1143) <= Limiter.ceiling && out(1143) > 0.88)
  }
}

package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.sound.{SoundBlock, SoundSpace, SpaceBlock}

import scala.collection.immutable.ArraySeq

/** What two ears get of a click, and what is in it. */
final class HeadProbe(val left: Array[Float], val right: Array[Float]) {
  def ears: ArraySeq[Array[Float]] = ArraySeq(left, right)

  /** by how many seconds the right ear is later, from what is common to both below that frequency */
  def lag(hertz: Double): Double = {
    def smooth(samples: Array[Float]): Array[Double] = {
      val width = SoundBlock.rate / hertz
      val window = Array.tabulate((2 * width).toInt + 1)(i => 0.5 + 0.5 * Math.cos(Math.PI * (i - width) / width))
      Array.tabulate(samples.length)(i => window.indices.map(k => if (i >= k) window(k) * samples(i - k) else 0.0).sum)
    }
    val (one, other) = (smooth(left), smooth(right))
    def common(lag: Int): Double = one.indices.map(i => if (i + lag >= 0 && i + lag < other.length) one(i) * other(i + lag) else 0.0).sum
    (-60 to 60).maxBy(common) / SoundBlock.rate.toDouble
  }
}


object HeadProbe {
  /** @param direction from the head: x to the left, y up, z ahead */
  def apply(space: SoundSpace, direction: Pga3dVector, metres: Double = 5): HeadProbe = {
    val blocks = 4
    val (left, right) = (new Array[Float](blocks * SoundBlock.frames), new Array[Float](blocks * SoundBlock.frames))
    val heard = new SpaceBlock
    for (i <- 0 until blocks) {
      heard.isFirst = i == 0
      java.util.Arrays.fill(heard.samples, 0f)
      if (i == 0) heard.samples(0) = 1
      heard.fromX = direction.x
      heard.fromY = direction.y
      heard.fromZ = direction.z
      heard.toX = direction.x
      heard.toY = direction.y
      heard.toZ = direction.z
      heard.metres = metres
      heard.left = new Array[Float](SoundBlock.frames)
      heard.right = new Array[Float](SoundBlock.frames)
      space.hear(heard)
      System.arraycopy(heard.left, 0, left, i * SoundBlock.frames, SoundBlock.frames)
      System.arraycopy(heard.right, 0, right, i * SoundBlock.frames, SoundBlock.frames)
    }
    new HeadProbe(left, right)
  }

  /** the mean over a band, each octave alike, 1 for a click that is not changed */
  def power(samples: Array[Float], from: Double, to: Double): Double = {
    val count = 24
    (0 until count).map { i =>
      val turn = 2 * Math.PI * from * Math.pow(to / from, (i + 0.5) / count) / SoundBlock.rate
      val real = samples.indices.map(k => samples(k) * Math.cos(turn * k)).sum
      val imaginary = samples.indices.map(k => samples(k) * Math.sin(turn * k)).sum
      real * real + imaginary * imaginary
    }.sum / count
  }

  def db(power: Double): Double = 10 * Math.log10(power)

  /** evenly over a sphere, but for the quarter below, from where nothing was measured */
  val directions: ArraySeq[Pga3dVector] = ArraySeq.tabulate(200) { i =>
    val y = 1 - 1.7 * (i + 0.5) / 200
    val angle = Math.PI * (1 + Math.sqrt(5)) * i
    val flat = Math.sqrt(1 - y * y)
    Pga3dVector(flat * Math.cos(angle), y, flat * Math.sin(angle))
  }
}

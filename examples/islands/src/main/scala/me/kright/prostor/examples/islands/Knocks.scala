package me.kright.prostor.examples.islands

import me.kright.prostor.sound.{NoiseBand, Resonator, SoundBlock, SoundClip}

import java.util.SplittableRandom
import scala.collection.immutable.ArraySeq

/** What happens once: wheels that touch, a crash, a fall into the sea. They are made by numbers at the first use, which takes some tenths of a second: beside the loop. */
object Knocks {
  /** the legs go in with a thump, and the tyres, which stood still, squeal until they turn as fast as the ground goes by */
  val touch: SoundClip = {
    val rubber = new NoiseBand(hertz = 1500, octaves = 1.5, seed = 31)
    val legs = new NoiseBand(hertz = 110, octaves = 2, seed = 32)
    var turn = 0.0
    SoundClip.of(seconds = 0.6) { t =>
      turn += (720 + 500 * t) / SoundBlock.rate
      val chirp = Math.exp(-Math.pow((t - 0.05) / 0.045, 2)) * (0.22 * Math.sin(2 * Math.PI * turn) + 0.12 * Math.sin(4 * Math.PI * turn) + 0.10 * rubber.next())
      val thump = Math.exp(-t / 0.09) * (0.5 * Math.sin(2 * Math.PI * 58 * t) + 0.12 * legs.next())
      rising(t, 0.004) * (chirp + thump) * falling(t, 0.6)
    }
  }

  /** a blow, metal that tears and folds, and what falls down after it */
  val crash: SoundClip = {
    val random = new SplittableRandom(33)
    val blow = new NoiseBand(hertz = 90, octaves = 2.5, seed = 34)
    val tear = new NoiseBand(hertz = 1400, octaves = 3, seed = 35)
    val sheets = Array(310.0, 473.0, 742.0, 1130.0, 1790.0, 2650.0).map(new Resonator(_, 0.05))
    var folding = 0.0
    SoundClip.of(seconds = 3.5) { t =>
      // blows come thick at first, then one by one
      if (random.nextDouble() < 60 * Math.exp(-t / 0.6) / SoundBlock.rate) folding = Math.max(folding, random.nextDouble() * Math.exp(-t / 1.4))
      folding *= Math.exp(-1 / (0.02 * SoundBlock.rate))
      val torn = folding * tear.next()
      val rings = sheets.map(_.next(torn)).sum
      rising(t, 0.002) * (0.7 * Math.exp(-t / 0.18) * blow.next() + 0.35 * Math.exp(-t / 0.10) * tear.next() + 0.35 * torn + 1.6 * rings) * falling(t, 3.5)
    }
  }

  /** a slap, and water that comes down again */
  val splash: SoundClip = {
    val slap = new NoiseBand(hertz = 180, octaves = 3, seed = 36)
    val spray = new NoiseBand(hertz = 3200, octaves = 2.5, seed = 37)
    val rain = new NoiseBand(hertz = 9, octaves = 2, seed = 38)
    SoundClip.of(seconds = 3) { t =>
      val comesDown = Math.exp(-Math.pow((t - 0.9) / 0.6, 2)) * Math.max(0, 1 + 0.4 * rain.next())
      rising(t, 0.003) * (0.8 * Math.exp(-t / 0.15) * slap.next() + (0.4 * Math.exp(-t / 0.35) + 0.16 * comesDown) * spray.next()) * falling(t, 3)
    }
  }

  private def rising(t: Double, seconds: Double): Double = Math.min(1, t / seconds)

  /** to nothing at the end */
  private def falling(t: Double, end: Double): Double = Math.min(1, (end - t) / 0.3)

  /** how loud they are is reckoned here too */
  def prepare(): Unit = for (clip <- ArraySeq(touch, crash, splash)) clip.loudness
}

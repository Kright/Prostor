package me.kright.prostor.voices

import me.kright.gametools.mathutil.MathUtil
import me.kright.prostor.sound.*

import scala.collection.immutable.ArraySeq

/** A tyre whose blocks stick and let go some hundred times a second as it slips.
 *
 * Its controls are those of [[TyreVoice.write]]. */
private[voices] final class TyreMachine(sound: TyreSound, seed: Long) extends VoiceMachine[TyreMachine] {
  private val hum = new NoiseBand(sound.humHertz, sound.humOctaves, seed)
  private val rub = new NoiseBand(hertz = 1100, octaves = 2.4, seed + 10)
  private var swishHertz = 330.0
  private val swish = new NoiseBand(swishHertz, octaves = 2.5, seed + 20)
  private val body = new Rings(sound.rings)
  private val stones = PulseTrain.even(ArraySeq(1.0, 0.8, 1.15, 0.9, 1.05, 0.7, 1.2), seed + 30)
  private var stoneBefore = 0.0
  private val bumps = new NoiseBand(hertz = 60, octaves = 3, seed + 60)
  /** a squeal wavers, slowly and fast */
  private val slow = new NoiseBand(hertz = 2.5, octaves = 3, seed + 40)
  private val fast = new NoiseBand(hertz = 50, octaves = 1.5, seed + 50)
  /** or their edges would lie over the squeal as a hiss */
  private val slowly = new Silencer(hertz = 30)
  private val softly = new Silencer(hertz = 200)
  private val rubber = new Silencer(sound.silencer)
  /** The blocks of a tread do not let go at one tone but in a bundle of them: they beat, and that is the rasp of a squeal. */
  private val lines = Array(1.0, 1 + 0.4 * sound.spread, 1 + sound.spread)
  /** of each line of the squeal */
  private val turns = new Array[Double](lines.length)
  private val third = sound.overtones * 4 / 9
  /** the mean square of the wave is 1 */
  private val ofWave = Math.sqrt(2 / (1 + sound.overtones * sound.overtones + third * third))
  private val squealing = SoundLevel.pascals(sound.squealDb)
  private val rubbing = SoundLevel.pascals(sound.rubDb)
  private val rolling = SoundLevel.pascals(sound.rollDb)
  stones.rise = 0.4

  def goOnFrom(before: TyreMachine): Unit = {
    stones.goOnFrom(before.stones)
    System.arraycopy(before.turns, 0, turns, 0, turns.length)
  }

  def render(from: Array[Double], to: Array[Double], pascals: Array[Array[Float]]): Unit = {
    if (stands(from) && stands(to)) return

    if (to(9) != swishHertz) {
      swishHertz = to(9)
      swish.tune(swishHertz, octaves = 2.5)
    }
    // seven stones in a round; a knock is as long as the foot of a tyre lets it be, however far it is to the next one
    stones.width = 0.6 / 7 * Math.min(1, TyreMachine.longestKnock / to(7))
    stones.unevenness = to(12)
    val round = to(0) / (7 * to(7)) / SoundBlock.rate
    val tone = sound.squealHertz * to(3) * (1.12 - 0.12 * to(2)) * (0.92 + 0.08 * Math.min(to(1) / sound.slipFull, 3))
    val (squealFrom, squealTo) = (squeal(from), squeal(to))
    val (rubFrom, rubTo) = (scrub(from), scrub(to))
    val (rollFrom, rollTo) = (roll(from), roll(to))
    val hasBumps = from(10) > 0 || to(10) > 0
    var i = 0
    while (i < SoundBlock.frames) {
      val share = i.toDouble / SoundBlock.frames
      val stone = stones.next(round)
      val knock = (stone - stoneBefore) * SoundBlock.rate * TyreMachine.ofStones * between(from, to, 6, share)
      stoneBefore = stone
      val bump = if (hasBumps) between(from, to, 10, share) * bumps.next() else 0
      val rolls = (rollFrom + (rollTo - rollFrom) * share) * (between(from, to, 5, share) * hum.next() + body.next(knock + bump) + between(from, to, 8, share) * swish.next())

      val (wavers, trembles) = (slowly.next(slow.next()), softly.next(fast.next()))
      val step = tone * (1 + 0.03 * wavers + 0.015 * trembles) / SoundBlock.rate
      var sticks = 0.0
      var k = 0
      while (k < turns.length) {
        turns(k) = (turns(k) + step * lines(k)) % 1
        sticks += TyreMachine.shares(k) * wave(turns(k))
        k += 1
      }
      val swells = Math.max(0.15, 1 + 0.45 * wavers + 0.2 * trembles)
      val squeals = (squealFrom + (squealTo - squealFrom) * share) * swells * sticks
      val rubs = (rubFrom + (rubTo - rubFrom) * share) * (1 + 0.3 * trembles) * rub.next()
      pascals(0)(i) = (squeals + rubber.next(rolls + rubs)).toFloat
      i += 1
    }
  }

  private def stands(row: Array[Double]): Boolean = row(0) < 0.05 && row(1) < sound.slipFull / 80

  private def between(from: Array[Double], to: Array[Double], control: Int, share: Double): Double = from(control) + (to(control) - from(control)) * share

  /** pascals, by the mean square */
  private def squeal(row: Array[Double]): Double = {
    val sticks = MathUtil.smoothStep(sound.slipFrom, sound.slipFull, row(1)) * (1 - 0.25 * MathUtil.smoothStep(3 * sound.slipFull, 5 * sound.slipFull, row(1)))
    squealing * sticks * row(2) * row(4)
  }

  private def scrub(row: Array[Double]): Double = rubbing * Math.pow(Math.min(row(1) / (2 * sound.slipFull), 1.125), 1.5) * row(2) * row(11)

  /** 30 dB for ten times the speed */
  private def roll(row: Array[Double]): Double = rolling * Math.pow(row(0) / 14, 1.5) * Math.sqrt(row(2))

  /** a tone with two weak overtones
   *
   * @param turn 0 to 1 */
  private def wave(turn: Double): Double = {
    val first = Math.cos(2 * Math.PI * turn)
    val second = 2 * first * first - 1
    ofWave * (first + sound.overtones * second + third * first * (2 * second - 1))
  }
}


private object TyreMachine {
  /** of a knock beside the hum */
  private inline val ofStones = 1.2e-3
  /** metres from one stone to the next up to which it grows with them */
  private inline val longestKnock = 0.11
  /** of the lines of a squeal, roots of their power */
  private val shares = Array(0.75, 0.5, 0.43)
}

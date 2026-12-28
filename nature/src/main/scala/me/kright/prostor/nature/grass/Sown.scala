package me.kright.prostor.nature.grass

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Where a blade, a flower or a tuft has its root in a square, metres from the middle, and what is by chance with it.
 *
 * @param rank from 0 to 1: far away those of the smallest stay
 * @param turn radians, where it leans
 * @param tone, tall, bent 0 to 1 */
private[nature] final class Sown(val x: Double, val z: Double, val rank: Double, val turn: Double, val tone: Double, val tall: Double, val bent: Double)


private[nature] object Sown {
  /** By their rank; any first ones of them stand all over the square.
   *
   * @param tufts so many, in which they stand nearer to each other, lean out of the middle and are alike; 0 for none */
  def of(count: Int, tufts: Int, seed: Int): ArraySeq[Sown] = {
    val random = new Random(seed)

    // the sequence of Roberts, 2018: the next point falls where there is most room
    def even(i: Int, step: Double): Double = GrassSquares.side * (((i * step + random.between(-0.02, 0.02)) % 1 + 1) % 1 - 0.5)

    def point(i: Int): (Double, Double) = (even(i, 0.7548776662466927), even(i, 0.5698402909980532))

    val middles = ArraySeq.tabulate(tufts)(i => (at = point(i), tone = random.nextDouble(), tall = random.nextDouble()))
    ArraySeq.tabulate(count) { i =>
      val (x, z) = point(i)
      val rank = (i + 0.5) / count
      val (turn, tone, tall, bent) = (random.nextDouble() * 2 * Math.PI, random.nextDouble(), random.nextDouble(), random.nextDouble())
      if (tufts == 0) new Sown(x, z, rank, turn, tone, tall, bent)
      else {
        // over an edge of the square is no tuft: they are too small for that to be seen
        val tuft = middles.minBy(tuft => Math.hypot(tuft.at(0) - x, tuft.at(1) - z))
        val (outX, outZ) = (x - tuft.at(0), z - tuft.at(1))
        new Sown(x - 0.25 * outX, z - 0.25 * outZ, rank, Math.atan2(outZ, outX) + 0.35 * (turn - Math.PI), 0.5 * (tone + tuft.tone), 0.6 * tall + 0.4 * tuft.tall, bent)
      }
    }
  }
}

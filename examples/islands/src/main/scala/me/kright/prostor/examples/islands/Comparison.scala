package me.kright.prostor.examples.islands

import scala.collection.immutable.ArraySeq

/** One thing of the picture that can be had in several ways, to be changed while one looks.
 *
 * @param ways   in words, the cheapest first
 * @param chosen the number of the way that is on, -1 for none of them */
final class Comparison(val name: String, val hint: String, val ways: ArraySeq[String])(val chosen: () => Int)(val choose: Int => Unit) {
  /** ms of the GPU for the whole frame, NaN where it is not known here */
  val times: Array[Double] = Array.fill(ways.size)(Double.NaN)

  def forget(): Unit = java.util.Arrays.fill(times, Double.NaN)
}

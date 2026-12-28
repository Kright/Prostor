package me.kright.prostor.voices

import scala.collection.mutable.ArrayBuffer

/** Its sound is its number.
 *
 * @param ran is told of each block it is asked for */
final class StepMachine(number: Int, ran: ArrayBuffer[Int]) extends VoiceMachine[StepMachine] {
  def render(from: Array[Double], to: Array[Double], pascals: Array[Array[Float]]): Unit = {
    ran += number
    java.util.Arrays.fill(pascals(0), number.toFloat)
  }

  def goOnFrom(before: StepMachine): Unit = ()
}

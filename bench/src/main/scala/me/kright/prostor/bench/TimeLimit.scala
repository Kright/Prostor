package me.kright.prostor.bench

import scala.collection.immutable.ArraySeq

/** What is less is not worth a word, or is of the start of a program: the memory it got makes the same pass 2 µs or a hundredth longer in all its turns. */
final case class TimeLimit(share: Double, ns: Double)


object TimeLimit {
  /** over any of them */
  val gpu: ArraySeq[TimeLimit] = ArraySeq(TimeLimit(share = 0.02, ns = 5_000), TimeLimit(share = 0.10, ns = 2_000))
  val cpu: ArraySeq[TimeLimit] = ArraySeq(TimeLimit(share = 0.10, ns = 50_000))
}

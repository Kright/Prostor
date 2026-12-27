package me.kright.prostor.importer

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Equal values get one number, in the order in which they come. */
private final class NumberedSet[T] {
  private val numbers = mutable.LinkedHashMap[T, Int]()

  def apply(value: T): Int = numbers.getOrElseUpdate(value, numbers.size)

  def all: ArraySeq[T] = numbers.keysIterator.to(ArraySeq.untagged)
}

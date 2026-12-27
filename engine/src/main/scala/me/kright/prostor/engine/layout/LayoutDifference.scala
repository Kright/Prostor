package me.kright.prostor.engine.layout

import me.kright.prostor.engine.given

import java.util.Objects
import scala.collection.immutable.TreeMap

private object LayoutDifference {
  /** Tells of each name whose value is another one, null where there is none. What is the same object in both costs a comparison of two references. */
  def each[T <: AnyRef](before: TreeMap[String, T], after: TreeMap[String, T])(nameOf: T => String)(tell: (T | Null, T | Null) => Unit): Unit = if (before ne after) {
    val (olds, news) = (before.valuesIterator, after.valuesIterator)

    def next(values: Iterator[T]): T | Null = if (values.hasNext) values.next() else null

    var old = next(olds)
    var now = next(news)
    while (old != null || now != null) {
      val order = if (old == null) 1 else if (now == null) -1 else if (old eq now) 0 else nameOf(old).compareTo(nameOf(now))
      if (order < 0) tell(old, null)
      else if (order > 0) tell(null, now)
      else if (!Objects.equals(old, now)) tell(old, now)
      if (order <= 0) old = next(olds)
      if (order >= 0) now = next(news)
    }
  }
}

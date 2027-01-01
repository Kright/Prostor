package me.kright.prostor.region

import org.locationtech.jts.geom.Envelope
import org.locationtech.jts.index.strtree.STRtree

import scala.jdk.CollectionConverters.*

/** Finds those of many things that are near a place, by the boxes around them; [[Jts.box]] makes one. Never changes, so any thread asks. */
final class PlaceIndex[T](things: IterableOnce[T])(boxOf: T => Envelope) {
  private val tree = new STRtree()
  for (thing <- things.iterator) tree.insert(boxOf(thing), thing)
  tree.build()

  /** whose boxes touch this one; the same things are always told in the same order, which is not that of `things` */
  def near(box: Envelope): collection.Seq[T] = tree.query(box).nn.asInstanceOf[java.util.List[T]].asScala

  def near(place: GroundPoint): collection.Seq[T] = near(Jts.box(place, place))
}

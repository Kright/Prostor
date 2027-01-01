package me.kright.prostor.osm

import scala.collection.immutable.ArraySeq

/** What a map has, laid out in metres and not yet understood: the tags are those of the map, of which only what nobody here reads is gone.
 *
 * @param leftOut how many things are broken: a way without its nodes, a ring that does not close */
final class MapFeatures(val spots: ArraySeq[MapSpot], val lines: ArraySeq[MapLine], val areas: ArraySeq[MapArea], val leftOut: Int = 0)

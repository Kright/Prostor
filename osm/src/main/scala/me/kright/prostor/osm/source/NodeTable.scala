package me.kright.prostor.osm.source

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

/** Places of millions of nodes, 24 bytes each.
 *
 * @param ids ascending */
private[osm] final class NodeTable(val ids: Array[Long], val places: FlatArray[GroundPoint]) {
  /** -1 or less if it is not there */
  def indexOf(id: Long): Int = java.util.Arrays.binarySearch(ids, id)

  def contains(id: Long): Boolean = indexOf(id) >= 0

  /** null if it is not there */
  def place(id: Long): GroundPoint | Null = {
    val i = indexOf(id)
    if (i < 0) null else places(i)
  }
}


private[osm] object NodeTable {
  val empty: NodeTable = new NodeTable(new Array(0), FlatArray[GroundPoint](0))

  /** @param places by the id of a node, in any order */
  def of(places: IterableOnce[(Long, GroundPoint)]): NodeTable = {
    val sorted = places.iterator.toArray.sortBy(_(0))
    new NodeTable(sorted.map(_(0)), sorted.iterator.map(_(1)).to(FlatArray))
  }

  /** of pieces that ascend each, as a file mostly has them one after another */
  def of(pieces: Array[NodeTable]): NodeTable = {
    val sorted = pieces.filter(_.ids.nonEmpty).sortBy(_.ids(0))
    val count = sorted.map(_.ids.length.toLong).sum
    if (count > Int.MaxValue / 2 - 8) throw new OsmException(s"$count nodes are too many for one place: take a smaller one")
    val table = new NodeTable(new Array[Long](count.toInt), FlatArray[GroundPoint](count.toInt))
    var at = 0
    for (piece <- sorted) {
      if (at > 0 && table.ids(at - 1) >= piece.ids(0)) throw new OsmException("the nodes of the extract are not in the order of their ids: sort it by `osmium sort`")
      System.arraycopy(piece.ids, 0, table.ids, at, piece.ids.length)
      System.arraycopy(piece.places.array, 0, table.places.array, at * 2, piece.ids.length * 2)
      at += piece.ids.length
    }
    table
  }
}

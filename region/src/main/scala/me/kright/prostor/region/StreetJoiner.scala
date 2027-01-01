package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import org.locationtech.jts.geom.Envelope

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** Streets of a list as those of a map are: where two cross on one layer, or one ends on another, both get a point there with the same node, and that is a junction.
 *
 * @param marks places on streets that need a point too: crossings, lights */
private[region] final class StreetJoiner(told: ArraySeq[Street], marks: ArraySeq[GroundPoint]) {
  import StreetJoiner.*

  private val added = ArrayBuffer.fill(told.length)(ArrayBuffer.empty[AddedNode])
  /** nodes that turned out to be at the place of another one */
  private val renamed = mutable.LongMap.empty[Long]
  private val pieces = new PlaceIndex(for ((street, i) <- told.zipWithIndex; piece <- 0 until street.line.points.size - 1) yield (i, piece))((i, piece) => boxOf(told(i), piece))

  for ((street, i) <- told.zipWithIndex; piece <- 0 until street.line.points.size - 1; (k, other) <- near(boxOf(street, piece)) if k > i) join(i, piece, k, other)
  for (mark <- marks; (i, piece) <- near(Jts.box(mark, mark))) {
    val points = told(i).line.points
    if (isOn(mark, points(piece), points(piece + 1))) meet(i, piece, mark, nodeAt(i, piece, mark).getOrElse(RegionId.at(mark)))
  }

  val streets: ArraySeq[Street] = told.zipWithIndex.map { (street, i) =>
    if (added(i).isEmpty && !street.nodes.exists(renamed.contains)) street else {
      val (points, nodes) = (ArrayBuffer.empty[GroundPoint], ArrayBuffer.empty[Long])
      def add(place: GroundPoint, node: Long): Unit = if (nodes.isEmpty || nodes.last != node && points.last != place) {
        points += place
        nodes += node
      }
      val byPiece = added(i).groupBy(_.piece)
      for (k <- 0 until street.line.points.size) {
        add(street.line.points(k), nodeOf(street.nodes(k)))
        for (one <- byPiece.getOrElse(k, ArrayBuffer.empty[AddedNode]).sortBy(_.along)) add(one.place, nodeOf(one.node))
      }
      street.copy(line = new GroundLine(FlatArray.from(points)), nodes = nodes.toArray)
    }
  }

  /** what is there now of a node that was told */
  def nodeOf(node: Long): Long = {
    var now = node
    while (renamed.contains(now)) now = renamed(now)
    now
  }

  private def boxOf(street: Street, piece: Int): Envelope = Jts.box(street.line.points(piece), street.line.points(piece + 1))

  private def near(box: Envelope): ArraySeq[(Int, Int)] = {
    box.expandBy(tolerance)
    pieces.near(box).to(ArraySeq).sorted
  }

  private def join(i: Int, piece: Int, k: Int, other: Int): Unit = {
    val (one, two) = (told(i), told(k))
    val (a, b, c, d) = (one.line.points(piece), one.line.points(piece + 1), two.line.points(other), two.line.points(other + 1))
    val ends = ArraySeq((a, isEnd(one, piece)), (b, isEnd(one, piece + 1)), (c, isEnd(two, other)), (d, isEnd(two, other + 1)))
    // an end that lies on the other: a bridge ends on a street of another layer too
    for ((end, isEnd) <- ends if isEnd && isOn(end, a, b) && isOn(end, c, d)) meet(i, piece, k, other, end)
    if (one.layer == two.layer && one.isTunnel == two.isTunnel) {
      val (way, across, off) = (b - a, d - c, c - a)
      val turn = way.cross(across)
      if (Math.abs(turn) > 1e-3 * way.length * across.length) {
        val (share, ofOther) = (off.cross(across) / turn, off.cross(way) / turn)
        if (share >= 0 && share <= 1 && ofOther >= 0 && ofOther <= 1) {
          val cross = a + way * share
          meet(i, piece, k, other, ends.map(_(0)).find(corner => (corner - cross).length < tolerance).getOrElse(Jts.rounded(cross)))
        }
      }
    }
  }

  private def meet(i: Int, piece: Int, k: Int, other: Int, place: GroundPoint): Unit = {
    val node = nodeAt(i, piece, place).orElse(nodeAt(k, other, place)).getOrElse(RegionId.at(place))
    meet(i, piece, place, node)
    meet(k, other, place, node)
  }

  private def meet(i: Int, piece: Int, place: GroundPoint, node: Long): Unit = nodeAt(i, piece, place) match {
    case Some(there) => if (nodeOf(there) != nodeOf(node)) renamed(nodeOf(there)) = nodeOf(node)
    case None => added(i) += new AddedNode(piece, (place - told(i).line.points(piece)).length, place, node)
  }

  private def nodeAt(i: Int, piece: Int, place: GroundPoint): Option[Long] = {
    val street = told(i)
    ArraySeq(piece, piece + 1).find(k => (street.line.points(k) - place).length < tolerance).map(street.nodes(_))
  }

  private def isEnd(street: Street, point: Int): Boolean = point == 0 || point == street.line.points.size - 1
}


private object StreetJoiner {
  /** metres: who reckons the end of a street on another one is off by less */
  val tolerance = 0.05

  def isOn(place: GroundPoint, from: GroundPoint, to: GroundPoint): Boolean = (place - place.nearestOn(from, to)).length < tolerance
}


private final class AddedNode(val piece: Int, val along: Double, val place: GroundPoint, val node: Long)

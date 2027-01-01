package me.kright.prostor.region.traffic

import me.kright.prostor.region.site.Chance
import me.kright.prostor.region.{GroundPoint, Rail, RailKind, RegionCell}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** Tracks of the map that are one, from a switch or an end to the next: mappers cut them where a platform begins.
 *
 * @param points of all of them, one after another
 * @param isEnd  whether it begins in this cell with nothing before it */
final class TrackChain(val rails: ArraySeq[Rail], points: ArraySeq[GroundPoint], isEnd: Boolean) {
  private val metres: Array[Double] = points.indices.iterator.scanLeft(0.0)((sum, i) => if (i == 0) 0 else sum + (points(i) - points(i - 1)).length).drop(1).toArray

  def id: Long = rails.iterator.map(_.id).min

  def length: Double = metres.last

  def at(along: Double): GroundPoint = {
    var i = 0
    while (i + 2 < metres.length && metres(i + 1) < along) i += 1
    points(i) + (points(i + 1) - points(i)) * ((along - metres(i)) / Math.max(metres(i + 1) - metres(i), 1e-9))
  }

  /** half of the tracks that end in a station: a train stands there and none comes */
  val isHeld: Boolean = isEnd && rails.exists(TrackChain.isMain) && Chance.of(id, "is held") < 0.5

  /** beside the lines, where trains and wagons wait */
  def isAside: Boolean = rails.forall(_.isSiding)
}


object TrackChain {
  /** trains go there */
  def isMain(rail: Rail): Boolean = rail.kind == RailKind.Train && !rail.isSiding

  /** of trains, on the ground */
  def of(plan: RegionCell): ArraySeq[TrackChain] = {
    val rails = plan.rails.filter(rail => (rail.kind == RailKind.Train || rail.kind == RailKind.Subway) && !rail.isTunnel && !rail.isBridge)
    val at = mutable.LongMap.empty[ArrayBuffer[Rail]]
    for (rail <- plan.rails; node <- rail.nodes) at.getOrElseUpdate(node, ArrayBuffer.empty) += rail
    val used = mutable.LongMap.empty[Unit]

    /** the only one that goes on from the end of another */
    def after(rail: Rail, node: Long): Rail | Null = {
      val here = at(node)
      if (here.length != 2) null else {
        val other = if (here(0).id == rail.id) here(1) else here(0)
        if (other.id != rail.id && !used.contains(other.id) && rails.exists(_.id == other.id) && isMain(other) == isMain(rail) && (other.nodes(0) == node || other.nodes.last == node)) other else null
      }
    }

    for (rail <- rails if !used.contains(rail.id)) yield {
      used(rail.id) = ()
      var chain = ArrayBuffer(rail)
      var nodes = ArrayBuffer.from(rail.nodes)
      var points = ArrayBuffer.tabulate(rail.line.points.size)(rail.line.points(_))
      for (_ <- 0 until 2) {
        var next = after(chain.last, nodes.last)
        while (next != null) {
          val found = next
          used(found.id) = ()
          val order = if (found.nodes(0) == nodes.last) found.nodes.indices else found.nodes.indices.reverse
          for (i <- order.tail) {
            nodes += found.nodes(i)
            points += found.line.points(i)
          }
          chain += found
          next = after(found, nodes.last)
        }
        // then the same from its other end
        chain = chain.reverse
        nodes = nodes.reverse
        points = points.reverse
      }
      def isEnd(i: Int): Boolean = at(nodes(i)).length == 1 && plan.contains(points(i))
      if (!isEnd(0) && isEnd(nodes.length - 1)) points = points.reverse
      new TrackChain(chain.to(ArraySeq), points.to(ArraySeq), isEnd = isEnd(0) || isEnd(nodes.length - 1))
    }
  }
}

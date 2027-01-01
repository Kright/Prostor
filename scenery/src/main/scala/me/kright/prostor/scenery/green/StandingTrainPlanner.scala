package me.kright.prostor.scenery.green

import me.kright.prostor.model.Placement
import me.kright.prostor.region.site.{AlongLine, CellSite, Chance}
import me.kright.prostor.region.traffic.TrackChain
import me.kright.prostor.region.{GroundPoint, Rail, RailKind}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Trains and wagons that stand on the side tracks of a cell and at the ends of lines.
 *
 * Of side tracks none goes over the border, for the next cell does not know of it. A train at the end of a line does, and it is of the cell where the line ends. */
final class StandingTrainPlanner(site: CellSite) {
  import StandingTrainPlanner.*
  import WagonShape.*
  import site.{plan, use}

  val trains: Standings = new Standings
  private val boxes: ArraySeq[(rail: Rail, west: Double, north: Double, east: Double, south: Double)] = plan.rails.filter(!_.isTunnel).map { rail =>
    val points = rail.line.points
    var (west, north, east, south) = (points(0).x, points(0).z, points(0).x, points(0).z)
    for (i <- 1 until points.size) {
      west = Math.min(west, points(i).x)
      north = Math.min(north, points(i).z)
      east = Math.max(east, points(i).x)
      south = Math.max(south, points(i).z)
    }
    (rail = rail, west = west, north = north, east = east, south = south)
  }

  for (track <- TrackChain.of(plan) if track.isHeld || track.isAside && Chance.of(track.id, "trains stand") < 0.72) addTo(track)

  private def addTo(track: TrackChain): Unit = {
    val luck = Chance.of(track.id, "which train")
    val isOfSubway = track.rails(0).kind == RailKind.Subway
    val isOfPeople = isOfSubway || track.isHeld || luck < 0.5
    var along = 6 + 30 * Chance.of(track.id, "first wagon")
    // before the hall and not in it
    if (track.isHeld) while (along < track.length && !isFree(track, track.at(along))) along += 4
    while (along < track.length - 20) {
      val start = track.at(along)
      // as many as hang together, then a gap
      val wagons = if (isOfPeople) {
        val middles = 2 + (4 * Chance.at(start, "how many")).toInt
        if (isOfSubway || luck < 0.28) SuburbHead +: ArraySeq.fill(middles)(SuburbMiddle) :+ SuburbTail
        else if (Chance.at(start, "engine") < 0.4) Engine +: ArraySeq.fill(middles + 1)(Coach) else ArraySeq.fill(middles + 2)(Coach)
      } else {
        val alike = ofFreight((Chance.at(start, "freight") * ofFreight.length).toInt)
        ArraySeq.tabulate(4 + (14 * Chance.at(start, "how many")).toInt)(i => if (Chance.at(start, s"wagon $i") < 0.7) alike else ofFreight((Chance.at(start, s"other $i") * ofFreight.length).toInt))
      }
      // the last of it is the first on the line, for it looks along it
      for (wagon <- wagons.reverseIterator if along < track.length) {
        put(track, wagon, along + wagon.length / 2)
        along += wagon.length
      }
      along += (if (track.isHeld) track.length else 8 + 60 * Chance.at(start, "gap"))
    }
  }

  private def put(track: TrackChain, wagon: WagonShape, middle: Double): Unit = if (middle + wagon.length / 2 < track.length - 2) {
    val (back, front) = (track.at(middle - wagon.bogie), track.at(middle + wagon.bogie))
    val at = (back + front) * 0.5
    val way = (front - back) * (1 / (front - back).length)
    val places = Array(at, at - way * (wagon.length / 2), at + way * (wagon.length / 2))
    if (places.forall(isFree(track, _))) {
      val (low, high) = (plan.heights.land(back.x, back.z), plan.heights.land(front.x, front.z))
      trains.add(wagon.source, Placement.at(at.x, (low + high) / 2 + 0.02, at.z, yaw = CellSite.yawOf(way), pitch = Math.atan2(high - low, (front - back).length)))
    }
  }

  private def isFree(track: TrackChain, place: GroundPoint): Boolean =
    (if (site.contains(place)) use.houses.metres(place) > 2 && use.roads.metres(place) > 1.5 && use.paths.metres(place) > 0.6 else track.isHeld) && !isByOther(track, place)

  /** two tracks that come together have no room for a wagon on one of them */
  private def isByOther(track: TrackChain, place: GroundPoint): Boolean = boxes.exists { box =>
    !track.rails.contains(box.rail) && place.x > box.west - room && place.x < box.east + room && place.z > box.north - room && place.z < box.south + room && AlongLine.nearest(box.rail.line, place).metres < room
  }
}


private object StandingTrainPlanner {
  /** from a track to a wagon on the next one, metres between their middles */
  private inline val room = 3.3
  private val ofFreight = Array(WagonShape.Tanker, WagonShape.Box, WagonShape.Open, WagonShape.Containers, WagonShape.Open)
}

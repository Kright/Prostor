package me.kright.prostor.examples.city

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{Placement, WorldCell}
import me.kright.prostor.region.*

import java.util.concurrent.{CompletableFuture, Executor}
import scala.collection.immutable.ArraySeq

/** Where one who comes down from above stands: on a pavement or a path near by, looking along it, the way he looked before if no house is in the way; on a square where he looked. */
final class PavementFinder(val ground: RegionGround, executor: Executor) {
  import PavementFinder.*

  private var asked: CompletableFuture[CityEye] | Null = null

  /** Null while it is sought, beside the loop: ask again in the next frame, the place of the first question holds. */
  def standing(x: Double, z: Double, yaw: Double): CityEye | Null = {
    val before = asked
    val now = if (before == null) CompletableFuture.supplyAsync(() => find(GroundPoint(x, z), yaw), executor).nn else before
    asked = if (now.isDone) null else now
    if (now.isDone) now.join() else null
  }

  private def find(at: GroundPoint, yaw: Double): CityEye = {
    ground.await(at.x, at.z, radius = farStreet + goodSight)
    val region = ground.region
    val cells = for (ix <- cellOf(at.x - farStreet) to cellOf(at.x + farStreet); iz <- cellOf(at.z - farStreet) to cellOf(at.z + farStreet); cell = WorldCell(ix, iz, RegionCell.side) if region.cells.contains(cell)) yield region.cell(cell)
    val forward = Placement.turn(yaw).axisZ
    val before = GroundPoint(forward.x, forward.z)
    val onSquare = cells.exists(_.areas.exists(area => area.kind == AreaKind.Square && area.shape.contains(at.x, at.z)))
    val here = for (way <- ArraySeq(before, before.right, before * -1, before.right * -1)) yield Stand(at, way, isOnBridge = true, if (onSquare) 0 else farStreet)
    val onStreets = for (cell <- cells; street <- cell.streets if isWalked(street); (asides, detour) = pavementsOf(street); i <- 0 until street.line.points.size - 1; aside <- asides; sign <- ArraySeq(1, -1)) yield {
      val (a, b) = (street.line.points(i), street.line.points(i + 1))
      val way = (b - a) * (1 / (b - a).length)
      val place = nearest(a, b, at) + way.right * aside
      Stand(place, way * sign, cell.decks.carries(street), (place - at).length + detour)
    }

    var best = here.head
    var least = Double.PositiveInfinity
    for (stand <- (here ++ onStreets).sortBy(_.metres).iterator.takeWhile(_.metres < least); case feet: Pga3dPoint <- Option(feetOf(stand))) {
      val sight = Math.min(ground.hit(feet + CityCamera.upright, Pga3dVector(stand.way.x, 0, stand.way.z), goodSight), goodSight)
      val turned = 1 - (stand.way.x * before.x + stand.way.z * before.z)
      val cost = stand.metres + goodSight - sight + halfTurn / 2 * turned
      if (cost < least) {
        least = cost
        best = stand
      }
    }
    val found = feetOf(best)
    val eye = (if (found == null) at.at(region.heights.land(at.x, at.z)) else found) + CityCamera.upright
    CityEye.looking(eye, eye + Pga3dVector(best.way.x, 0, best.way.z))
  }

  /** where he comes to who is put there; null where nobody can stand */
  private def feetOf(stand: Stand): Pga3dPoint | Null = {
    val (told, place) = (new RegionPoint, stand.place)
    val over = if (stand.isOnBridge) Double.PositiveInfinity else ground.region.heights.land(place.x, place.z)
    val wanted = place.at(ground.floor(place.x, over, place.z))
    val pushed = ground.push(wanted, CityCamera.halfOfMan)
    ground.floorAt(pushed.x, pushed.y, pushed.z, told)
    if (told.water > CityCamera.deepest || (pushed - wanted).norm > 0.6) null else pushed.copy(y = told.height)
  }
}


private object PavementFinder {
  /** For who comes down each metre less that he sees is as bad as one more to go, */
  private inline val goodSight = 30.0
  /** to look back as so many, */
  private inline val halfTurn = 16.0
  /** and to stand in a yard or on grass as a street so far away. */
  private inline val farStreet = 60.0

  private def cellOf(metres: Double): Int = Math.floor(metres / RegionCell.side).toInt

  private def nearest(a: GroundPoint, b: GroundPoint, to: GroundPoint): GroundPoint = {
    val (way, out) = (b - a, to - a)
    val square = way.x * way.x + way.z * way.z
    if (square == 0) a else a + way * Math.clamp((out.x * way.x + out.z * way.z) / square, 0.0, 1.0)
  }

  private def isWalked(street: Street): Boolean = !street.isTunnel && !street.isPassage && street.access != StreetAccess.Nobody && (street.kind match {
    // yards, car parks, and where nobody stands
    case StreetKind.Motorway | StreetKind.Trunk | StreetKind.Service | StreetKind.Cycleway | StreetKind.Crossing | StreetKind.Steps => false
    case _ => true
  })

  /** Metres from the middle of a street to the right, by the houses, for trees stand at the kerb; and how many more one goes for a better one: a carriageway without a pavement mostly has one beside it that is a line of its own. */
  private def pavementsOf(street: Street): (asides: ArraySeq[Double], detour: Double) = {
    val pavement = street.width / 2 + GroundPlan.pavementWidth(street) - 0.4
    if (!street.kind.isForCars) (ArraySeq(0.0), 0.0)
    else street.sidewalk match {
      case StreetSides.Both => (ArraySeq(pavement, -pavement), 0.0)
      case StreetSides.Right => (ArraySeq(pavement), 0.0)
      case StreetSides.Left => (ArraySeq(-pavement), 0.0)
      case StreetSides.None => (ArraySeq(street.width / 4, -street.width / 4), if (GroundPlan.isRoad(street)) 15.0 else 0.0)
    }
  }
}


/** @param way    level, of the length 1
 * @param isOnBridge if one is there; else he is under it
 * @param metres from the place that was asked for, and what is added to them */
private final case class Stand(place: GroundPoint, way: GroundPoint, isOnBridge: Boolean, metres: Double)

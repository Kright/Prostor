package me.kright.prostor.scenery.green

import me.kright.prostor.region.site.{AlongLine, CellSite, Chance}
import me.kright.prostor.region.traffic.StreetLanes
import me.kright.prostor.region.{AreaKind, GroundPoint, RegionArea, Street}


/** Cars along kerbs and on parkings. */
final class StandingCarPlanner(site: CellSite, isLeftHand: Boolean) {
  import site.{plan, use}

  val cars: Standings = new Standings

  /** three circles for each car that stands already */
  private val taken = new CrownGrid(plan.square)

  // what the map draws as a parking goes before what is guessed at the kerb beside it
  for (area <- plan.areas if area.kind == AreaKind.Parking) addTo(area)
  for (street <- plan.streets if street.kind.isForCars) addAlong(street)

  /** not into another one: strips of two streets, of a street and of a parking lie over each other, and on the inside of a bend there is less room */
  private def add(shape: CarShape, place: GroundPoint, ahead: GroundPoint, sunk: Double): Unit = {
    val circles = Array(-1, 0, 1).map(i => place + ahead * (i * (shape.length / 2 - 0.8)))
    if (!circles.exists(taken.isNear(_, StandingCarPlanner.radius))) {
      circles.foreach(taken.add(_, StandingCarPlanner.radius))
      val color = (Chance.at(place, "paint") * CarPaints.colors.length).toInt
      cars.add(shape.source, site.lying(place, ahead, CarPaints.scaleOf(color), sunk))
    }
  }

  private def addAlong(street: Street): Unit = {
    val lanes = StreetLanes.of(street, isLeftHand)
    val busy = 0.45 + 0.5 * Chance.of(street.id, "how many stand")
    for ((strip, side) <- Array(lanes.standingLeft -> -1.0, lanes.standingRight -> 1.0) if strip > 0) {
      val isAcross = strip > 3
      val aside = side * (street.width / 2 - (if (isAcross) 2.4 else 1.02))
      AlongLine.every(street.line, from = 3, step = if (isAcross) 2.6 else 5.7) { (along, on, way) =>
        val shuffled = on + way * (if (isAcross) 0 else 0.7 * (Chance.at(on, "shuffle") - 0.5))
        val at = shuffled + way.right * aside
        if (Chance.at(at, "stands") < busy && site.contains(at) && !isByJunction(street, on) && use.houses.metres(at) > 1.2 && use.rails.metres(at) > 1.9) {
          // on the side where they drive the other way they look the other way
          val looksBack = !street.isOneWay && (side < 0) != isLeftHand
          add(CarShape.standing(Chance.at(at, "car")), at, if (isAcross) way.right * side else if (looksBack) way * -1 else way, CellSite.sunk(street))
        }
      }
    }
  }

  private def isByJunction(street: Street, at: GroundPoint): Boolean =
    street.nodes.indices.exists(i => (street.line.points(i) - at).length < 9 && (site.isJunction(street.nodes(i)) || i == 0 || i == street.nodes.length - 1))

  private def addTo(area: RegionArea): Unit = {
    val (along, sides) = ShapeAxes.of(area.shape)
    val across = along.right
    val busy = 0.5 + 0.4 * Chance.of(area.id, "how many stand")
    if (area.wholeArea < 24) {
      if (Chance.of(area.id, "stands") < busy && site.contains(area.shape.middle)) addIfRoom(area, area.shape.middle, along)
    } else {
      val box = area.shape.toJts.getEnvelopeInternal.nn
      val middle = area.shape.middle
      val half = Math.hypot(box.getWidth, box.getHeight) / 2 + 8
      // two rows nose to nose, then a way to drive; a narrow one has one row at each side at most
      val period = 16.5
      val first = if (sides.z < 14) (if (sides.z < 9) Array(0.0) else Array(-sides.z / 2 + 2.6)) else Array(-2.6, 2.6)
      for (row <- -(half / period).toInt to (half / period).toInt; offset <- first if sides.z >= 14 || row == 0; k <- -(half / 2.6).toInt to (half / 2.6).toInt) {
        val at = middle + across * (row * period + offset) + along * (k * 2.6)
        if (Chance.at(at, "stands") < busy && site.contains(at) && area.shape.contains(at.x, at.z)) addIfRoom(area, at, if (Chance.at(at, "nose") < 0.7) across else across * -1)
      }
    }
  }

  private def addIfRoom(area: RegionArea, at: GroundPoint, ahead: GroundPoint): Unit = {
    val corners = for (a <- Array(-1.9, 1.9); b <- Array(-0.7, 0.7)) yield at + ahead * a + ahead.right * b
    if (use.water.metres(at) > 2 && corners.forall(corner => area.shape.contains(corner.x, corner.z) && use.houses.metres(corner) > 0.4) && use.paths.metres(at) > 0.8) add(CarShape.standing(Chance.at(at, "car")), at, ahead, sunk = 0)
  }
}


private object StandingCarPlanner {
  /** metres: half of a car across, with its mirrors; from nose to nose it leaves 0.3 m */
  private inline val radius = 0.95
}

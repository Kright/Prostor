package me.kright.prostor.examples

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.model.LinearColor
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.osm.{OsmRegion, Place}
import me.kright.prostor.region.*
import me.kright.prostor.scenery.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** A real place with a new quarter in it: `sbt "quarter suburb"`. Within 170 m of the middle the houses of the map go, and those of the program stand along the same streets. `sbt "quarter suburb 22 street"` by night from the ground. */
@main def quarter(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val region = OsmRegion.open(Place.read(own.headOption.getOrElse("suburb")), UserFolders.ofEngine.cache.resolve("osm"), told = println(_))
  val sky = new ScenerySky(region.middle, startHour = own.lift(1).fold(15.0)(_.toDouble))
  val district = GroundShape.of(ArraySeq.tabulate(32)(i => GroundPoint.ofCompass(i * Math.PI / 16) * 170))
  val houses = newHouses(region, district)
  val changed = region.withBuildings("quarter", houses, within = district)
  val ground = region.heights.land(0, 0)
  val (from, to) = own.lift(2).getOrElse("near") match {
    case "far" => (Pga3dPoint(-300, ground + 420, 700), Pga3dPoint(0, ground, 0))
    case "street" => beforeHouse(region, houses.minBy(house => (house.foot - GroundPoint(0, 0)).length))
    case _ => (Pga3dPoint(-60, ground + 90, 260), Pga3dPoint(0, ground, 0))
  }
  Using.resource(Scenery.app("Quarter", 1600, 900, run, sky.environment))(app => flyOver(app, sky, changed, from, to))
}

/** three to five storeys on both sides of each street of the district, clear of all streets and of each other */
def newHouses(region: Region, district: GroundShape): ArraySeq[Building] = {
  val streets = region.cells.cells.take(4).map(region.cell).flatMap(_.streets).filter(street => street.kind.isForCars && !street.isTunnel)
  val lines = streets.map(street => (line = street.line.toJts, clear = street.width / 2 + 4))
  val shapes = ArrayBuffer.empty[GroundShape]
  for (street <- streets; side <- ArraySeq(-1, 1); along <- 14 to street.line.length.toInt by 25) {
    val (place, way) = street.line.at(along)
    val shape = GroundShape.along(way, place + way.right * (side * (street.width / 2 + 14)), length = 17, width = 12)
    if (district.contains(shape.middle.x, shape.middle.z)) {
      val house = shape.toJts
      if (lines.forall(other => other.line.distance(house) > other.clear) && shapes.forall(_.toJts.distance(house) > 6)) shapes += shape
    }
  }
  shapes.zipWithIndex.map { (shape, number) =>
    Building.of(shape, levels = 3 + number % 3, kind = BuildingKind.Apartments, roof = RoofShape.Flat, id = number).copy(colour = if (number % 2 == 0) LinearColor(0.75, 0.73, 0.68) else LinearColor(0.55, 0.22, 0.12))
  }.to(ArraySeq)
}

/** from its street, a head over the ground */
private def beforeHouse(region: Region, house: Building): (Pga3dPoint, Pga3dPoint) = {
  val street = region.cells.cells.take(4).map(region.cell).flatMap(_.streets).filter(_.kind.isForCars).minBy(_.line.toJts.distance(house.shape.toJts))
  val nearest = (0 to street.line.length.toInt).minBy(along => (street.line.at(along).place - house.foot).length)
  val eye = street.line.at(if (nearest > 35) nearest - 35 else nearest + 35).place
  (eye.at(region.heights.land(eye.x, eye.z) + 1.7), house.foot.at(region.heights.land(house.foot.x, house.foot.z) + 5))
}

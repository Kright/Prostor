package me.kright.prostor.examples

import me.kright.prostor.engine.*
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.osm.{OsmRegion, Place}
import me.kright.prostor.region.GroundPoint
import me.kright.prostor.scenery.{Scenery, SceneryLayer}

import scala.util.Using

/** A place with something of the program's own beside all that is usual there: `sbt "turbines rothenburg"` has a wind turbine in each large field. */
@main def turbines(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val region = OsmRegion.open(Place.read(own.headOption.getOrElse("rothenburg")), UserFolders.ofEngine.cache.resolve("osm"), told = println(_))
  Using.resource(Scenery.app("Turbines", 1280, 720, run)) { app =>
    val first = region.cells.cells.iterator.flatMap(cell => WindTurbineLayer.placesIn(region.cell(cell))).nextOption()
    playRegion(app, region, SceneryLayer.usual(region) :+ new WindTurbineLayer, sight = first.getOrElse(GroundPoint(0, 0)))
  }
}

package me.kright.prostor.examples.city

import me.kright.prostor.engine.HeadlessRun
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.osm.{OsmException, OsmRegion, Place}
import me.kright.prostor.scenery.{Scenery, SceneryLayer, ScenerySky}

import scala.util.Using

/** A city from OpenStreetMap: `examples/city/README.md`. */
@main def city(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  try {
    val chosen = CityOptions.read(own)
    val cache = UserFolders.ofEngine.cache.resolve("osm")
    if (chosen.isCount) println(new CityCount(if (chosen.isRefresh) OsmRegion.refresh(chosen.place, cache, println(_)) else OsmRegion.open(chosen.place, cache, println(_))).table) else {
      val sky = new ScenerySky(chosen.place.middle, chosen.hour, chosen.day, chosen.clouds)
      Using.resource(Scenery.app("City", chosen.width, chosen.height, run, sky.environment, panels = true, inspector = true))(app =>
        new CityProgram(app, sky, SceneryLayer.usual, cache, chosen, isForgiving = app.headless == null).run())
    }
  } catch {
    case e: OsmException =>
      System.err.println(e.getMessage)
      sys.exit(2)
  }
}

package me.kright.prostor.examples

import me.kright.prostor.engine.*
import me.kright.prostor.model.LinearColor
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.osm.{OsmRegion, Place}
import me.kright.prostor.region.{Building, Region}
import me.kright.prostor.scenery.*

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A place with houses that look as the program says: `sbt "looks prague heights"`, each coloured by its height, or `sbt "looks prague brick"`, all of brick, without traffic. */
@main def looks(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val region = OsmRegion.open(Place.read(own.headOption.getOrElse("prague")), UserFolders.ofEngine.cache.resolve("osm"), told = println(_))
  Using.resource(Scenery.app("Looks", 1280, 720, run)) { app =>
    playRegion(app, region, if (own.lift(1).contains("brick")) ofBrick(region) else byHeight(region))
  }
}

/** what is not in the list is neither made nor paid for */
def ofBrick(region: Region): ArraySeq[SceneryLayer] =
  ArraySeq(new GroundLayer(region), new HouseLayer("brick 1")((house, usual) => usual.copy(style = HouseStyle.Brick, wall = LinearColor(0.3, 0.09, 0.05))), new GreenLayer(region))

def byHeight(region: Region): ArraySeq[SceneryLayer] =
  ArraySeq(new GroundLayer(region), new HouseLayer("heights 1")((house, _) => HouseLook.plain(colorOf(house))))      // another name for other colours: far houses are kept on the disk by it

/** blue under 8 m, yellow at 20, red from 40 on */
private def colorOf(house: Building): LinearColor = {
  val high = Math.clamp((house.height - 8) / 32, 0.0, 1.0)
  LinearColor(0.05 + 0.6 * Math.min(1, 2 * high), 0.12 + 0.4 * (1 - Math.abs(2 * high - 0.8)), 0.5 * Math.max(0, 1 - 3 * high))
}

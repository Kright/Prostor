package me.kright.prostor.scenery.green

import me.kright.prostor.engine.{ExampleTests, HeadlessRun, ProstorApp}
import me.kright.prostor.model.{CellRange, LinearColor, Placement, WorldCell}
import me.kright.prostor.region.{GeoPoint, RegionCell, RegionHeights, RegionOfCells}
import me.kright.prostor.scene.SceneModel
import me.kright.prostor.scenery.{CellDetail, GreenLayer, ScenerySky, ShownCell}
import me.kright.prostor.view.ClearNoon

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

class GreenLifeSuite extends ExampleTests {
  cardTest("the night comes when things of a cell that has left were told of the day") { card =>
    val heights = RegionHeights.level(20, waterLevel = 17)
    val region = new RegionOfCells("nowhere", CellRange(-1, -1, 0, 0, RegionCell.side), heights)(RegionCell(_, heights))
    val layer = new GreenLayer(isLeftHand = false)
    Using.resource(new ProstorApp("test", 160, 90, new HeadlessRun(6), environment = ClearNoon(), types = layer.materials, card = sameAs(card), cache = null)) { app =>
      val life = layer.life(app, region)
      val cell = ShownCell(WorldCell(0, 0, RegionCell.side), CellDetail.Near)
      def follow(hour: Double): Unit = {
        assert(app.nextFrame())
        val view = app.look(Placement.at(0, 25, 0).pose)
        life.follow(view, app.dt, hour)
        app.draw(view)
      }
      def load(thing: StreetThing): SceneModel = Using.resource(Arena.ofShared()) { memory =>
        given Arena = memory
        val shape = new ThingShape
        shape.box(ThingFinish.LampGlass, LinearColor.white, -1, 0, -1, 1, 1, 1)
        app.scene.load(ThingMaterial.model(thing.toString, shape.mesh(thing.toString)))
      }
      val sign = load(StreetThing.StopSign)
      val lamp = load(StreetThing.Lantern)
      life.arrived(cell, ArraySeq(app.scene.add(sign, Placement.id), app.scene.add(lamp, Placement.id)))
      follow(hour = 12)
      life.left(cell)
      sign.close()
      follow(hour = 23)
      follow(hour = 12)
      life.close()
    }
  }
  cardTest("lamps are lit by the sun and with all else that glows, whatever the clock says: in the afternoon of a winter, not in the early morning of a northern summer") { card =>
    val sky = new ScenerySky(GeoPoint.ofDegrees(60, 25))
    Using.resource(new ProstorApp("test", 64, 36, new HeadlessRun(1), environment = sky.environment, types = ArraySeq(ThingMaterial.materialType), card = sameAs(card), cache = null)) { app =>
      val night = new ThingNight(app)
      def share(day: Int, hour: Double): Double = {
        sky.day = day
        sky.hour = hour
        night.follow(hour)
        assert(night.share == sky.night, s"day $day, $hour h")
        night.share
      }
      assert(share(day = 355, hour = 12) == 0 && share(day = 355, hour = 17) == 1 && share(day = 355, hour = 8) > 0.9)
      assert(share(day = 172, hour = 4) == 0 && share(day = 172, hour = 0) > 0.9)
    }
  }
}

package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.{AppEye, HeadlessRun, ProstorApp}
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.{LinearColor, LodLimits, Material}
import me.kright.prostor.sky.{Clouds, EarthSky, SkyClock}

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Pictures of [[Yards]], to be judged by eye: `shots=<name>:<x>,<z>,<up>,<yaw>,<pitch>[,<zoom>];…` in degrees, `to=` a folder, `hour=`, `clouds=`, `size=<width>x<height>`; `bare` for the land alone, `over` for
 * yards on a land without plots, `empty` for plots without yards, `ribbon` for the [[Ribbon]] in place of them, `crowns=<from>,<whole>` of its [[GroundLimits]], `versions` for a mesh of it with all of them,
 * `nograss`, `nowoods` */
@main def plotSheet(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val words = own.map(_.split("=", 2)).map(word => word(0) -> word.lift(1).getOrElse("")).toMap
  val sky = new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = words.getOrElse("hour", "10").toDouble), clouds = Clouds(cover = words.getOrElse("clouds", "0.25").toDouble))
  val size = words.getOrElse("size", "1600x900").split('x').map(_.toInt)
  Using.resource(new ProstorApp("Plots", size(0), size(1), run, environment = sky, types = Nature.types :+ Yard.yard)) { app =>
    val crowns = words.getOrElse("crowns", "2.5,9").split(',').map(_.toDouble)
    val land = if (words.contains("ribbon")) Ribbon.landWith(GroundLimits(crownsFrom = crowns(0), crownsWhole = crowns(1))) else if (words.contains("bare") || words.contains("over")) Yards.bare else Yards.land
    val eye = new AppEye(app)
    val nature = new Nature(app, land, NatureLook(grass = if (words.contains("nograss")) GrassLook.none else GrassLook(), woods = if (words.contains("nowoods")) WoodsLook.none else WoodsLook()))
    if (words.contains("ribbon") && !words.contains("empty")) {
      val asphalt = Material("asphalt", baseColor = LinearColor(0.055, 0.055, 0.058), roughness = 0.9)
      app.build("ribbon")(Ribbon.model(asphalt, asphalt.copy(name = "verge", baseColor = LinearColor(0.17, 0.15, 0.12)), if (words.contains("versions")) LodLimits.none else LodLimits(most = 1)))
    }
    val yards = if (words.contains("ribbon") || words.contains("bare") || words.contains("empty")) ArraySeq.empty[LoadedModel] else Yards.all.map(Yard.show(app, _))
    for (shot <- words("shots").split(';')) {
      val name = shot.takeWhile(_ != ':')
      val at = shot.drop(name.length + 1).split(',').map(_.toDouble)
      val camera = new FlyingCamera(Pga3dPoint(at(0), land.surface(at(0), at(1)) + at(2), at(1)), yaw = Math.toRadians(at(3)), pitch = Math.toRadians(at(4)))
      for (_ <- 0 until 3) if (app.nextFrame()) {
        eye.follow()
        val view = app.look(camera.pose, zoom = at.lift(5).getOrElse(1.0))
        nature.follow(view)
        yards.foreach(Yard.paint(app, nature.ground, _))
        app.draw(view)
      }
      app.savePng(Path.of(words("to"), s"$name.png"))
    }
  }
}

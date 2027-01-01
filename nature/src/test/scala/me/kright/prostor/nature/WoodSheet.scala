package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.{AppEye, HeadlessRun, ProstorApp}
import me.kright.prostor.sky.{Clouds, EarthSky, Planet, SkyClock}

import java.nio.file.Path
import scala.util.Using

/** Pictures of far woods, to be judged by eye: `shots=<name>:<x>,<z>,<up>,<yaw from the sun>,<pitch>[,<zoom>];…` in degrees, `to=` a folder, `hour=`, `haze=` metres to be seen through the air, `clouds=`,
 * `end=` of the woods, `kinds=oak,birch`, `size=<width>x<height>`; `island` for a wooded one in a sea, `mountain` for the [[Mountain]] with its belts, `mixed` for the usual wood on it, `nowoods` for the ground alone.
 * Over the mountain the yaw is from +z and not from the sun */
@main def woodSheet(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val words = own.map(_.split("=", 2)).map(word => word(0) -> word.lift(1).getOrElse("")).toMap
  val planet = words.get("haze").fold(Planet.earth)(metres => Planet.earth.hazy(metres.toDouble, scaleHeight = 700))
  val sky = new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 172, solarHour = words.getOrElse("hour", "12").toDouble), planet, Clouds(cover = words.getOrElse("clouds", "0").toDouble))
  val size = words.getOrElse("size", "1600x900").split('x').map(_.toInt)
  val isMountain = words.contains("mountain")
  val land = if (isMountain) Mountain.land else if (words.contains("island")) Land(Lands.island(half = 3000, high = 350, seed = 7), water = 0, cover = (_, _) => 0.95) else Land(Lands.hills(high = 200, seed = 3), cover = (_, _) => 0.95)
  val kinds = words.get("kinds").fold(WoodsLook.mixed)(names => WoodsLook.mixed.filter((kind, _) => names.split(',').contains(kind.name)))
  val woods = if (words.contains("nowoods")) WoodsLook.none else if (isMountain && !words.contains("mixed")) Mountain.woods.copy(end = words.getOrElse("end", "5000").toDouble) else WoodsLook(kinds, end = words.getOrElse("end", "5000").toDouble)
  Using.resource(new ProstorApp("Woods", size(0), size(1), run, environment = sky, types = Nature.types)) { app =>
    val eye = new AppEye(app)
    val nature = new Nature(app, land, NatureLook(woods = woods))
    val sun = sky.heavens.sun
    for (shot <- words("shots").split(';')) {
      val name = shot.takeWhile(_ != ':')
      val at = shot.drop(name.length + 1).split(',').map(_.toDouble)
      val camera = new FlyingCamera(Pga3dPoint(at(0), land.surface(at(0), at(1)) + at(2), at(1)), yaw = (if (isMountain) 0 else Math.atan2(-sun.x, sun.z)) + Math.toRadians(at(3)), pitch = Math.toRadians(at(4)))
      for (_ <- 0 until 30) if (app.nextFrame()) {
        eye.follow()
        val view = app.look(camera.pose, zoom = at.lift(5).getOrElse(1.0))
        nature.follow(view)
        app.draw(view)
      }
      app.savePng(Path.of(words("to"), s"$name.png"))
    }
  }
}

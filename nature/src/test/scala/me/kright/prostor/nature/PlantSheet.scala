package me.kright.prostor.nature

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.engine.{AppEye, HeadlessRun, ProstorApp}
import me.kright.prostor.model.Placement
import me.kright.prostor.scene.NodeLod
import me.kright.prostor.sky.*

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A row of each kind on level ground, to be judged by eye: `at=<x>,<up>,<z>`, `look=<yaw>,<pitch>` in degrees, `hour=`, `kinds=oak,birch`, `gap=` metres, `version=` */
@main def plantSheet(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val words = own.map(_.split("=", 2)).map(word => word(0) -> word(1)).toMap
  val sky = new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = words.getOrElse("hour", "10").toDouble), Planet.earth.hazy(45_000, scaleHeight = 700), Clouds(cover = words.getOrElse("clouds", "0").toDouble))
  Using.resource(new ProstorApp("Plants", 1600, 900, run, environment = sky, types = Ground.types ++ Plants.types)) { app =>
    val land = Land(Lands.level((_, _) => 0, 0, 0, 9000, 0), cover = (_, _) => 0)
    val ground = new Ground(app, land)
    val names = words.getOrElse("kinds", "oak,birch,spruce,pine,dead,bush").split(',')
    val kinds = WoodsLook.mixed.map(_._1).filter(kind => names.contains(kind.name)).sortBy(kind => names.indexOf(kind.name))
    val gap = words.getOrElse("gap", "11").toDouble
    for ((kind, i) <- kinds.zipWithIndex; shape <- 1 to 2) {
      val x = (i - 0.5 * (kinds.size - 1)) * gap
      val z = (shape - 1) * -gap
      val loaded = app.build(s"${kind.name}$shape", FlatArray.from(ArraySeq(Placement.at(x, 0, z, yaw = shape, scale = 1))))(Plants.model(kind, shape))
      words.get("version").foreach(version => app.scene.fixVersion(loaded.root, version.toInt))
    }
    val at = words.getOrElse("at", "0,3,30").split(',').map(_.toDouble)
    val look = words.getOrElse("look", "0,5").split(',').map(angle => Math.toRadians(angle.toDouble))
    val camera = new FlyingCamera(Pga3dPoint(at(0), at(1), at(2)), yaw = look(0), pitch = look(1))
    val eye = new AppEye(app)
    while (app.nextFrame()) {
      eye.follow()
      val view = app.look(camera.pose)
      ground.follow(view)
      app.draw(view)
    }
  }
}

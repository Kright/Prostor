package me.kright.prostor.nature

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.engine.{AppEye, AppSettings, HeadlessRun, ProstorApp}
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.Placement
import me.kright.prostor.sky.{EarthSky, SkyClock}
import me.kright.prostor.view.Exposure

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Plants beside a road, to see how their versions change: by night, lit by two headlamps a metre below the eye, with pixels as small as those of 1440 lines over 41.7°.
 * The eye goes from 80 to 10 m before them at 17 m/s, or, with `still=<metres>`, stands there while `lodPixels` goes from `from=` to `to=`, so that nothing but the versions changes.
 * `kinds=oak,birch`, `hour=` for a day, `band=` of the versions, `pixels=` of them */
@main def plantDrive(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val words = own.map(_.split("=", 2)).map(word => word(0) -> word(1)).toMap
  val frames = if (run == null) 1 else run.frames
  val isNight = !words.contains("hour")
  val sky = new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = words.getOrElse("hour", "0").toDouble))
  val names = words.getOrElse("kinds", "bush").split(',')
  val kinds = WoodsLook.mixed.filter((kind, _) => names.contains(kind.name))
  val land = Land((_, _) => 0, cover = (x, z) => if (Math.abs(x) > 3.5 && Math.abs(x) < 14 && z > 100 && z < 135) 0.8 else 0)
  val settings = AppSettings(lodPixels = words.getOrElse("pixels", "1").toDouble, lodBand = words.getOrElse("band", "0.01").toDouble)
  Using.resource(new ProstorApp("Drive", 1920, 720, run, environment = sky, types = Ground.types ++ Woods.types, startWith = _ => settings)) { app =>
    val ground = new Ground(app, land)
    val woods = new Woods(app, land, WoodsLook(kinds, seed = 11), new Wind(app, x = 0, z = 0), ground.windows)
    val car = app.scene.add(Placement.id, "car")
    if (isNight) {
      for (side <- ArraySeq(-0.6, 0.6)) app.lights.add(Lamp(Beam.cone(candela = 30_000, inner = 0.2, outer = 0.75), LampColor.ofKelvin(4300), reach = 170), app.scene.add(Placement.at(side, 0.65, 2), "lamp", car))
      app.exposure = Exposure.ofEv100(1)
    }
    val eye = if (isNight) null else new AppEye(app)
    while (app.nextFrame()) {
      val done = (app.frameNumber - 1.0) / Math.max(frames - 1, 1)
      val far = words.get("still").fold(Math.max(80 - 17 * (app.frameNumber - 1) * app.dt, 10.0))(_.toDouble)
      if (words.contains("still")) {
        val (from, to) = (words.getOrElse("from", "0.25").toDouble, words.getOrElse("to", "6").toDouble)
        app.settings = app.settings.copy(lodPixels = from * Math.pow(to / from, done))
      }
      if (eye != null) eye.follow()
      // the maps of a lamp that moves are drawn in each frame
      app.scene.move(car, Placement.at(0, 0.0001 * (app.frameNumber % 2), 100 - far))
      val view = app.look(Pga3dTranslator.addVector(Pga3dVector(0, 1.65, 100 - far)).toMotor, fovY = 0.3766)
      ground.follow(view)
      woods.follow(view)
      app.draw(view)
    }
  }
}

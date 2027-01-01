package me.kright.prostor.examples

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.loading.{CellForm, CellWorld, PartModel}
import me.kright.prostor.model.{CellRange, Placement}
import me.kright.prostor.scene.SceneLimits
import me.kright.prostor.sky.{EarthSky, SkyClock}

import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Hills over 300 × 300 km, all of them made of numbers while one flies. With `forms` the squares of each size have a colour of their own. */
@main def hills(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val sky = new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 172, solarHour = 8))
  Using.resource(new ProstorApp("Hills", 1280, 720, run, environment = sky, sceneLimits = _ => SceneLimits(geometryBytes = 400 << 20)))(playHills(_, hasForms = own.contains("forms")))
}

def playHills(app: ProstorApp, hasForms: Boolean = false): Unit = {
  val land = new HillLand(hasForms)
  val cells = CellRange.around(west = -150_000, north = -150_000, east = 150_000, south = 150_000, side = 500)
  val world = new CellWorld(app.world, "hills 1", cells, CellForm.doubling(side = 500, most = 32_000), box = land.box)((cell, form) =>
    ArraySeq(PartModel(Placement.at(cell.middleX, 0, cell.middleZ))(land.model(cell))))

  val camera = new FlyingCamera(Pga3dPoint(0, land.height(0, 0) + 250, 0))
  camera.lookAt(Pga3dPoint(3000, land.height(0, 0) - 150, 8000))
  val eye = new AppEye(app)
  while (app.nextFrame()) {
    camera.fly(app.input, app.dt)
    eye.follow()
    val viewpoint = app.look(camera.pose)
    world.follow(viewpoint)
    if (world.shareOfAll < 1) app.text.line(f"${100 * world.shareOfAll}%.0f %%", y = 0.5)
    app.draw(viewpoint)
  }
}

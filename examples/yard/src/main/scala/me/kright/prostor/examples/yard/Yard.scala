package me.kright.prostor.examples.yard

import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.scenefile.{Layout, LayoutException}
import me.kright.prostor.sky.{EarthSky, Heavens}

import java.io.IOException
import java.nio.file.Path
import scala.util.Using

/** A yard that is written by hand: change a line of `examples/yard/yard.jsonl` while this runs, or export a model of it once more, and save it. Another file may be named before the options. */
@main def yard(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val file = Path.of(own.headOption.getOrElse("examples/yard/yard.jsonl"))
  val noon = new EarthSky(Heavens.over(latitude = 0.97, dayOfYear = 172, solarHour = 12))
  Using.resource(new ProstorApp("Yard", 1280, 720, run, environment = noon))(playYard(_, file))
}

def playYard(app: ProstorApp, file: Path): Unit = {
  val yard = app.stand(Layout.read(file)).onFailure((model, why) => println(s"$model: ${why.getMessage}"))
  val start = yard.layout.thing("start")
  val camera = new FlyingCamera(start.at, yaw = start.yaw)
  val eye = new AppEye(app)
  var readAt = file.toFile.lastModified

  while (app.nextFrame()) {
    val changedAt = file.toFile.lastModified
    // 0 while an editor puts a new file in the place of the old one
    if (changedAt != 0 && changedAt != readAt) {
      try {
        yard.show(Layout.read(file))
        readAt = changedAt
      } catch {
        case e: LayoutException =>
          println(e.getMessage)
          readAt = changedAt
        // somebody still writes it: the next turn tries again
        case _: IOException => ()
      }
    }
    yard.readChanged()
    eye.follow()
    camera.fly(app.input, app.dt)
    app.draw(app.look(camera.pose))
  }
}

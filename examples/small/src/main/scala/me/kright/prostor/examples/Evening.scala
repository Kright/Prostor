package me.kright.prostor.examples

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.*
import me.kright.prostor.sky.{Clouds, EarthSky, SkyClock}
import org.lwjgl.glfw.GLFW.*

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** The program that `docs/guide.md` builds step by step: a box that jumps between lanterns while the evening goes on. The lanterns are read from the folder `models`, or from the one that is named. */
@main def evening(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val clock = new SkyClock(latitude = 0.84, dayOfYear = 172, solarHour = 19.5, pace = 120)
  val sky = new EarthSky(clock, clouds = Clouds(cover = 0.4))
  val file = new SettingsFile(Path.of("evening.txt"), usual = AppSettings(eye = EyeSettings(leastNits = 1), border = 64))
  if (file.refusal != null) println(file.refusal)
  val settings = if (run == null) file.saved else file.usual
  Using.resource(new ProstorApp("Evening", 1280, 720, run, inspector = true, environment = sky, startWith = _.nearest(settings))) { app =>
    playEvening(app, sky, models = Path.of(own.headOption.getOrElse("models")))
    if (run == null) {
      file.save(app.settings)
      if (file.refusal != null) println(file.refusal)
    }
  }
}

def playEvening(app: ProstorApp, sky: EarthSky, models: Path): Unit = {
  val stone = Material("stone", baseColor = LinearColor(0.35, 0.33, 0.3), roughness = 0.8)
  val paint = Material("paint", baseColor = LinearColor(0.8, 0.2, 0.04), roughness = 0.4)
  app.build("floor")(Model(SolidMesh.box("floor", -30, -0.2, -30, 30, 0, 30), stone))
  val box = app.build("box")(Model(SolidShape.Box.mesh("box", Pga3dVector(1, 1, 1)), paint))

  val posts = ArraySeq.tabulate(6)(i => Placement.at(if (i % 2 == 0) -3 else 3, 0, 5.0 * i, scale = 0.17))
  val lanterns = app.load(models.resolve("Lantern.glb"), FlatArray.from(posts))
  lanterns.onFailure(why => println(why.getMessage))

  val bulb = Lamp(Beam.point(candela = 900), LampColor.ofKelvin(2700))
  val lamps = app.lights.add(bulb, lanterns.root, "LanternPole_Lantern")

  val camera = new FlyingCamera(Pga3dPoint(0.5, 1.7, -7))
  val eye = new AppEye(app)

  val physics = new FixedStep(1.0 / 120)
  var (x, y, z) = (0.0, 0.0, 0.0)
  var rising = 0.0
  var jumps = 0

  while (app.nextFrame()) {
    camera.fly(app.input, app.dt)

    eye.follow()
    sky.advance(app.dt)
    lamps.factor = if (sky.heavens.sun.y < 0.05) 1 else 0

    x += 4 * app.dt * app.input.axis(GLFW_KEY_LEFT, GLFW_KEY_RIGHT)
    z += 4 * app.dt * app.input.axis(GLFW_KEY_UP, GLFW_KEY_DOWN)
    if (app.input.wasPressed(GLFW_KEY_SPACE) && y == 0) {
      rising = 5
      jumps += 1
    }
    physics.advance(app.dt) {
      rising -= 9.8 * physics.step
      y = Math.max(0, y + rising * physics.step)
    }
    app.scene.move(box.root, Placement.at(x, y, z))

    app.text.line(s"jumps: $jumps", y = 0.08)
    app.draw(app.look(camera.pose))
  }
}

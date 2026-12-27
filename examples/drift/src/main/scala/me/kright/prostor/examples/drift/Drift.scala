package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.*
import me.kright.prostor.engine.panel.LoadingPanel
import me.kright.prostor.examples.street.{Street, Vienna}
import me.kright.prostor.tracks.{GroundTracks, TrackKind}
import me.kright.prostor.light.{LightGlsl, LightSettings}
import me.kright.prostor.sky.{Clouds, EarthSky}
import me.kright.prostor.smoke.{Smoke, SmokeKind, SmokeSettings}
import me.kright.prostor.text.TextAlign

import java.nio.file.Path
import scala.util.Using

/** A car whose tyres smoke and leave black tracks as they slide, on a square, to be driven through what it has left, and along a street round a block that begins and ends there: W spins the wheels, S brakes,
 * A and D steer, the space bar locks the rear ones. The mouse looks round it, the wheel goes nearer; C goes to the seat of the driver, where the arrows turn the left mirror, to somebody who stands aside,
 * and back. Words beside the options of a run without a window: an hour, 21.6 by itself, and after it a cover of clouds, `seat` or `aside` to start there, `billows` for the other look of the smoke,
 * `norays` for no reflections by rays, which are there by themselves on a discrete card that can: `13 0.8 seat --headless 600 --png drift.png`. */
@main def drift(options: String*): Unit = {
  val (run, words) = HeadlessRun.split(options)
  val known = DriftView.values.map(_.toString) ++ Seq("billows", "norays")
  for (word <- words if word.toDoubleOption.isEmpty && !known.contains(word)) throw new IllegalArgumentException(s"no $word; there are an hour, a cover of clouds after it, ${known.mkString(", ")}")
  val numbers = words.flatMap(_.toDoubleOption)
  val sky = Vienna.sky(hour = numbers.headOption.getOrElse(21.6), clouds = numbers.lift(1).fold[Clouds | Null](null)(cover => Clouds(cover = cover)))
  val smoke = new Smoke(sky, LightGlsl.airLight)
  val tyre = if (words.contains("billows")) SmokeKind.tyreBillows else SmokeKind.tyre
  val file = Roadster.file()
  if (file == null) println(s"There is no examples/drift/roadster.glb in ${Path.of("").toAbsolutePath} or above it: start this in the folder of Prostor.")
  else Using.resource(new ProstorApp("Drift", 1280, 720, run, inspector = true, environment = smoke, hasRays = !words.contains("norays"),
    startWith = limits => limits.nearest(limits.withRaysIfDiscrete(driftSettings)))) { app =>
    playDrift(app, smoke, file, tyre, DriftView.values.find(view => words.contains(view.toString)).getOrElse(DriftView.behind))
  }
}

/** By night the eye is not to get used to the black around the light of the headlamps, or that burns to white. The car is never far, and a point in place of its many small lenses is a spot between them. */
private[examples] val driftSettings: AppSettings = AppSettings(eye = EyeSettings(leastNits = 0.03), light = LightSettings(lampPixels = 0))

/** It is gone so soon that the car is seen through its own smoke: 45 m²/s of [[SmokeKind.tyre]], which lives for 22 s, hid it for seconds. */
private def thinned(tyre: SmokeKind): SmokeKind = tyre.copy(life = 4.8, rise = 0.25)

/** @param file of the [[Roadster]]
 * @param tyre its smoke is made thinner here */
def playDrift(app: ProstorApp, smoke: Smoke, file: Path, tyre: SmokeKind = SmokeKind.tyre, start: DriftView = DriftView.behind): Unit = {
  if (!app.device.physical.discrete) smoke.settings = SmokeSettings.light
  val lanterns = Street.lamps(app.lights, Town.build(app))
  val model = app.load(file)
  val car = new SlidingCar(Town.obstacles)
  val lamps = new RoadsterLamps(app.lights, model)
  val cabin = app.lights.addPreciseBox(model.root, Roadster.cabinBox)
  val physics = new FixedStep(1.0 / 240)
  val rubber = app.scope(new GroundTracks(app.scene, TrackKind.rubber, metres = 3000))
  val tyres = Roadster.wheels.map(wheel => (wheel = wheel, smoke = smoke.source(thinned(tyre)), track = rubber.source()))
  val body = smoke.body(Roadster.box, Roadster.cabinBox)
  val camera = new CarCamera(start)
  val mirror = new DoorMirror(app.scene)
  val eye = new AppEye(app)
  val loading = new LoadingPanel(app)

  while (app.nextFrame()) {
    eye.follow()
    smoke.below match {
      case sky: EarthSky => sky.advance(app.dt)
      case _ => ()
    }
    // the town is seen at once, and the car goes when its model is there
    loading.draw()
    if (model.isLoaded) physics.advance(app.dt)(car.step(app.input, physics.step))
    car.show(app.scene, model, physics.share)
    lamps.show(app.exposure, car.isBraking, car.isGoingBack)
    lanterns.factor = if (Street.isDark(app.environment)) 1 else 0

    val pose = car.pose(physics.share)
    body.move(pose, car.velocity)
    for (tyre <- tyres) {
      val slide = car.slideOf(tyre.wheel)
      val contact = pose.origin + pose.axisX * tyre.wheel.x + pose.axisZ * tyre.wheel.z
      tyre.track.touch(contact, normal = Pga3dVector(0, 1, 0), width = 0.19, strength = Math.clamp((slide.norm - 1) / 6, 0.0, 1.0))
      tyre.smoke.emit(contact + Pga3dVector(0, 0.05, 0), slide * 0.5 + Pga3dVector(0, 0.4, 0), amount = 4.2 * Math.clamp((slide.norm - 2.5) / 7, 0.0, 1.0))
    }
    smoke.advance(app.dt)
    rubber.advance(app.dt)

    camera.turn(app.input, pose, app.dt)
    val isInside = camera.view == DriftView.seat
    cabin.isOn = isInside
    if (isInside) mirror.turn(model.node("mirror_left"), app.input, app.dt)
    if (app.window != null) tellKeys(app, car, camera)
    app.draw(app.look(camera.pose(pose, car.seat(physics.share)), fovY = if (camera.view == DriftView.aside) 0.3 else 1))
  }
}

/** the address, the keys until the car is driven, and how the mouse comes back when it was let go */
private def tellKeys(app: ProstorApp, car: SlidingCar, camera: CarCamera): Unit = {
  app.text.line("kright.me/en/prostor", x = 0.98, y = 0.03, size = 0.024, align = TextAlign.Right)
  if (!car.isDriven) {
    app.text.line("W S  go, brake     A D  steer     space  lock the rear wheels     arrows  the left mirror, from the seat", y = 0.88, size = 0.03)
    app.text.line("mouse, wheel  look round, nearer     C  another view: behind, the seat, aside     Esc  free the mouse     F1  panels", y = 0.92, size = 0.03)
  }
  if (!app.input.needsPointer && !camera.hasMouse) app.text.line("click in the window: look around by the mouse again", y = 0.84, size = 0.03)
}

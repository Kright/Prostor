package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.*
import me.kright.prostor.engine.panel.LoadingPanel
import me.kright.prostor.examples.sounds.{DemoSound, Gamepad, KeyList, WavRun}
import me.kright.prostor.examples.street.Vienna
import me.kright.prostor.examples.town.Town
import me.kright.prostor.model.Placement
import me.kright.prostor.tracks.{GroundTracks, TrackKind}
import me.kright.prostor.light.{LightGlsl, LightSettings}
import me.kright.prostor.sky.{Clouds, EarthSky}
import me.kright.prostor.smoke.{Smoke, SmokeKind, SmokeSettings}
import me.kright.prostor.sound.SoundWorld
import me.kright.prostor.text.TextAlign

import org.lwjgl.glfw.GLFW.GLFW_GAMEPAD_BUTTON_BACK

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A car whose tyres smoke and leave black tracks as they slide, on a square, to be driven through what it has left, and along a street round a block that begins and ends there: W spins the wheels, S brakes,
 * A and D steer, the space bar locks the rear ones, Shift presses the clutch, so that the engine is heard alone. The mouse looks round it, the wheel goes nearer; C goes to the seat of the driver, where the arrows turn the left mirror, to somebody who stands aside,
 * and back. A gamepad does all of it too, [[DriveKeys]], and the list on the screen tells it until F1. Words beside the options of a run without a window: an hour, 21.6 by itself, and after it a cover of clouds, `seat` or `aside` to start there, `billows` for the other look of the smoke,
 * `norays` for no reflections by rays, which are there by themselves on a discrete card that can: `13 0.8 seat --headless 600 --png drift.png`.
 * Tab or Start opens what is told of the sound, its tuning, and the way out. `--wav drive.wav seat` writes half a minute of it into a file, `rev` the engine alone, `nowalls` as on an open field: [[ScriptedDrive]], [[WavRun]].
 * With and without a window `six`, `eight` and `diesel` are other engines, and `engine.exhaust.silencer=1800` and `tuning=car.txt` other numbers: [[CarTuning]]. */
@main def drift(options: String*): Unit = {
  val wav = WavRun.of(options)
  if (wav != null) {
    val (tuning, words) = CarTuning.of(wav.words)
    val views = words.filter(word => word != "nowalls" && word != "rev").map(word => DriftView.values.find(_.toString == word).getOrElse(throw new IllegalArgumentException(s"no $word; there are headphones, nowalls, rev, ${CarTuning.engines.map(_.name).mkString(", ")}, tuning=a file, engine.hum=2, ${DriftView.values.mkString(", ")}")))
    val script = if (words.contains("rev")) ScriptedDrive.rev else ScriptedDrive.town
    wav.write(script.record(_, views.headOption.getOrElse(DriftView.behind), tuning), walls = if (words.contains("nowalls")) null else TownWalls.mesh())
    return
  }

  val (run, all) = HeadlessRun.split(options)
  val (tuning, words) = CarTuning.of(all.to(ArraySeq))
  val known = DriftView.values.map(_.toString) ++ Seq("billows", "norays")
  for (word <- words if word.toDoubleOption.isEmpty && !known.contains(word)) throw new IllegalArgumentException(s"no $word; there are an hour, a cover of clouds after it, ${known.mkString(", ")}")
  val numbers = words.flatMap(_.toDoubleOption)
  val sky = Vienna.sky(hour = numbers.headOption.getOrElse(21.6), clouds = numbers.lift(1).fold[Clouds | Null](null)(cover => Clouds(cover = cover)))
  val smoke = new Smoke(sky, LightGlsl.airLight)
  val tyre = if (words.contains("billows")) SmokeKind.tyreBillows else SmokeKind.tyre
  val file = Roadster.file()
  if (file == null) println(s"There is no examples/drift/roadster.glb in ${Path.of("").toAbsolutePath} or above it: start this in the folder of Prostor.")
  else Using.resource(new ProstorApp("Drift", 1280, 720, run, inspector = true, environment = smoke, types = Town.types, hasRays = !words.contains("norays"),
    startWith = limits => limits.nearest(limits.withRaysIfDiscrete(driftSettings)))) { app =>
    val sound = if (run == null) DemoSound.open(app, "drift-sound.txt", new SoundWorld) else null
    playDrift(app, smoke, file, tyre, sound = sound, start = DriftView.values.find(view => words.contains(view.toString)).getOrElse(DriftView.behind), tuning = tuning)
  }
}

/** By night the eye is not to get used to the black around the light of the headlamps, or that burns to white. The car is never far, and a point in place of its many small lenses is a spot between them. */
private[examples] val driftSettings: AppSettings = AppSettings(eye = EyeSettings(leastNits = 0.3), light = LightSettings(lampPixels = 0))

/** It is gone so soon that the car is seen through its own smoke: 45 m²/s of [[SmokeKind.tyre]], which lives for 22 s, hid it for seconds. */
private def thinned(tyre: SmokeKind): SmokeKind = tyre.copy(life = 4.8, rise = 0.25)

/** @param file  of the [[Roadster]]
 * @param tyre  its smoke is made thinner here
 * @param sound null for a silent drive
 * @param pad   without a window it is what a test makes up */
def playDrift(app: ProstorApp, smoke: Smoke, file: Path, tyre: SmokeKind = SmokeKind.tyre, start: DriftView = DriftView.behind, from: Placement = Placement.id, sound: DemoSound | Null = null, pad: Gamepad = new Gamepad, tuning: CarTuning = CarTuning()): Unit = {
  if (!app.device.physical.discrete) smoke.settings = SmokeSettings.light
  val town = Town.build(app)
  val model = app.load(file)
  val car = new SlidingCar(Town.obstacles, from, Town.ground.height)
  val lamps = new RoadsterLamps(app.lights, model)
  val cabin = app.lights.addPreciseBox(model.root, Roadster.cabinBox)
  val physics = new FixedStep(1.0 / 240)
  val rubber = app.scope(new GroundTracks(app.scene, TrackKind.rubber, metres = 3000))
  val tyres = Roadster.wheels.map(wheel => (wheel = wheel, smoke = smoke.source(thinned(tyre)), track = rubber.source()))
  val body = smoke.body(Roadster.box, Roadster.cabinBox)
  val camera = new CarCamera(start, Town.obstacles)
  val mirror = new DoorMirror(app.scene)
  val eye = new AppEye(app)
  val loading = new LoadingPanel(app)
  if (sound != null) sound.surround(TownWalls.mesh())
  val gearbox = new Gearbox
  val gear = new GearWindow(app.scene, model)
  val heard = if (sound == null) null else new CarSound(sound.world, gearbox, Town.ground.surface, tuning)
  val hands = new DriverHands
  // in place of the pad while the menu has it
  val noPad = new Gamepad
  val menu = if (sound == null || heard == null) null else new DriftMenu(app, sound, heard, pad)
  val keys = new KeyList(app)

  while ((menu == null || !menu.isLeaving) && app.nextFrame()) {
    eye.follow()
    smoke.below match {
      case sky: EarthSky =>
        sky.advance(app.dt)
        val clock = sky.clock
        if (clock != null) town.show(clock.solarHour)
      case _ => ()
    }
    // the town is seen at once, and the car goes when its model is there
    loading.draw()
    if (app.window != null) pad.read(app.input)
    val free = if (menu != null && menu.draw()) noPad else pad
    val asked = hands.controls(app.input, free)
    if (model.isLoaded) {
      physics.advance(app.dt)(car.step(asked, physics.step, gearbox.speed))
      gearbox.follow(car, app.dt)
    }
    car.show(app.scene, model, physics.share, turns = gearbox.needle)
    gear.follow(car, gearbox)
    lamps.show(app.exposure, car.isBraking, car.isGoingBack)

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

    camera.turn(app.input, free, pose, app.dt)
    val isInside = camera.view == DriftView.seat
    cabin.isOn = isInside
    if (isInside) mirror.turn(model.node("mirror_left"), app.input, free, app.dt)
    if (free.wasPressed(GLFW_GAMEPAD_BUTTON_BACK)) keys.isShown = !keys.isShown
    if (app.window != null) tell(app, keys, if (pad.isConnected) DriveKeys.pad else DriveKeys.keys, camera)
    val eyes = camera.pose(pose, car.seat(physics.share))
    if (heard != null) heard.follow(car, pose, eyes, camera.view, dt = if (model.isLoaded) app.dt else 0)
    app.draw(app.look(eyes, fovY = if (camera.view == DriftView.aside) 0.3 else 1))
  }
}

/** the address, the keys or the buttons, and how the mouse comes back when it was let go */
private def tell(app: ProstorApp, list: KeyList, keys: DriveKeys, camera: CarCamera): Unit = {
  app.text.line("kright.me/en/prostor", x = 0.98, y = 0.03, size = 0.024, align = TextAlign.Right)
  list.draw(keys.first, keys.groups, column = 0.085)
  if (!app.input.needsPointer && !camera.hasMouse) app.text.line("click in the window: look around by the mouse again", y = 0.84, size = 0.03)
}

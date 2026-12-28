package me.kright.prostor.bench

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.{AppEye, ProstorApp}
import me.kright.prostor.examples.islands.{Archipelago, IslandsGame, IslandsWorld, Pilot, PlaneBones, PlaneModel, PlaneTrail, Race, Stick, WorldTime}
import me.kright.prostor.view.{Environment, Viewpoint}
import me.kright.prostor.model.Placement
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.smoke.Smoke

import scala.collection.immutable.ArraySeq

/** the example `islands` */
object IslandsScenes {
  private def skyOf(environment: Environment): EarthSky = environment match {
    case sky: EarthSky => sky
    case smoke: Smoke => skyOf(smoke.below)
    case other => throw new IllegalStateException(s"$other is not the sky of the islands")
  }

  private def stand(app: ProstorApp, hour: Double): Unit = {
    skyOf(app.environment).twinkle = 0
    val clock = skyOf(app.environment).clock.nn
    clock.solarHour = hour
    clock.pace = 0
  }

  private val sunset = new BenchScene("islands", "a ground from heights, a sea with waves, woods, the low sun ahead", 1280, 720, settings = IslandsGame.settings, types = IslandsGame.types,
    isTimed = true, environment = _ => IslandsGame.sky())((app, _) => {
    val ground = new Archipelago
    val race = new Race(ground)
    while (race.seconds < 13) race.step(Pilot.stick(race.flight, race.wayAhead, throttle = 0.9), dt = 1.0 / 120)
    val world = new IslandsWorld(app, skyOf(app.environment), ground, race)
    val time = new WorldTime
    time.advance(13)
    stand(app, hour = 17.43)
    val eye = new AppEye(app)
    app.exposure = 1e-4
    () => {
      eye.follow()
      time.advance(app.dt)
      world.show(race.flight.pose, time)
      val plane = race.flight.pose
      shown(world, app.look(Placement.looking(plane.origin - plane.axisZ * 13.5 + Pga3dVector(0, 3.4, 0), plane.origin + plane.axisZ * 22).pose, fovY = 0.95))
    }
  })

  private val fromAbove = new BenchScene("islands-from-above", "the whole archipelago and the open sea around it, as far as the map of its depths does not go", 1280, 720,
    settings = IslandsGame.settings, types = IslandsGame.types, environment = _ => IslandsGame.sky())((app, _) => {
    val ground = new Archipelago
    val race = new Race(ground)
    val world = new IslandsWorld(app, skyOf(app.environment), ground, race)
    val time = new WorldTime
    stand(app, IslandsGame.startHour)
    app.exposure = 1e-4
    () => {
      time.advance(app.dt)
      world.show(race.flight.pose, time)
      shown(world, app.look(Placement.looking(Pga3dPoint(6500, 2600, 5200), Pga3dPoint(1500, 0, -600)).pose, fovY = 1.2))
    }
  })

  private val plane = new BenchScene("plane", "the plane of the islands from near, in its paint that mirrors by rays: its parts at rest, and turned as far as they go under four times its weight", 1600, 800,
    hasRays = true)((app, _) => {
    def stand(x: Double, stick: Stick, load: Double): Unit = {
      val shown = app.build("plane")(PlaneModel())
      app.scene.move(shown.root, Placement.at(x, 0, 0, yaw = 0.5, pitch = -0.15))
      val bones = new PlaneBones
      bones.set(stick, propeller = 0.6, load)
      shown.bend(bones.places)
    }
    stand(x = 5.2, Stick.rest, load = 0)
    stand(x = -5.2, Stick(pitch = 1, roll = 1, yaw = 1, throttle = 1), load = 4)
    val view = app.look(Placement.looking(Pga3dPoint(0, 7, -11), Pga3dPoint(0, 0, -0.5)).pose, fovY = 0.8)
    () => BenchView(view)
  })

  private val lacquer = new BenchScene("islands-lacquer", "the plane from below, whose paint mirrors by rays itself, the shore and the land 200 m under it", 1280, 720, frames = 24,
    settings = IslandsGame.settings, types = IslandsGame.types, hasRays = true, environment = _ => IslandsGame.sky())((app, _) => {
    val ground = new Archipelago
    val race = new Race(ground)
    val world = new IslandsWorld(app, skyOf(app.environment), ground, race)
    val time = new WorldTime
    stand(app, hour = 16)
    app.exposure = 1e-4
    race.fly(Placement.looking(Pga3dPoint(900, 200, -700), Pga3dPoint(800, 200, -700)))
    () => {
      world.show(race.flight.pose, time)
      shown(world, app.look(Placement.looking(Pga3dPoint(906, 196, -703), Pga3dPoint(900, 200, -700)).pose, fovY = 0.8))
    }
  })

  private val inCloud = new BenchScene("islands-in-cloud", "the inside of a cloud by a low sun: bright and pale, lighter towards the sun, which is on the left, the plane fades in it", 1280, 720,
    settings = IslandsGame.settings, types = IslandsGame.types, isTimed = true, environment = _ => IslandsGame.sky())((app, _) => {
    val sky = skyOf(app.environment)
    val ground = new Archipelago
    val world = new IslandsWorld(app, sky, ground, new Race(ground))
    val time = new WorldTime
    val eye = new AppEye(app)
    val plane = Placement.looking(Pga3dPoint(2400, 1450, 1200), Pga3dPoint(2400, 1450, 1100)).pose
    sky.clock.nn.solarHour = 17.22
    () => {
      eye.follow()
      time.advance(app.dt)
      world.show(plane, time)
      shown(world, app.look(Placement.looking(plane.origin - plane.axisZ * 12 + Pga3dVector(0, 2.4, 0), plane.origin + plane.axisZ * 22).pose, fovY = 0.95))
    }
  })

  private val trail = new BenchScene("islands-trail", "the smoke the plane draws at noon, from the usual place behind it: a faint veil, the sea and the shore are seen through it", 1280, 720,
    settings = IslandsGame.settings, types = IslandsGame.types, isTimed = true, environment = _ => IslandsGame.smoke(IslandsGame.sky()))((app, _) => {
    val ground = new Archipelago
    val race = new Race(ground)
    val smoke = app.environment.asInstanceOf[Smoke]
    val trail = new PlaneTrail(smoke, ground, isWeak = false)
    while (race.seconds < 15) {
      race.step(Pilot.stick(race.flight, race.wayAhead, throttle = 0.9), dt = 1.0 / 120)
      trail.show(race.flight.pose, race.flight.velocity.norm, seconds = 1.0 / 120)
    }
    val world = new IslandsWorld(app, skyOf(smoke), ground, race)
    val time = new WorldTime
    time.advance(15)
    stand(app, hour = 12)
    val eye = new AppEye(app)
    app.exposure = 1e-4
    () => {
      eye.follow()
      world.show(race.flight.pose, time)
      val plane = race.flight.pose.origin
      val ahead = race.flight.velocity.normalizedByNorm
      shown(world, app.look(Placement.looking(plane - ahead * 12 + Pga3dVector(0, 2.4, 0), plane + ahead * 22).pose, fovY = 0.95))
    }
  })

  val all: ArraySeq[BenchScene] = ArraySeq(sunset, fromAbove, plane, lacquer, inCloud, trail)

  private def shown(world: IslandsWorld, view: Viewpoint): BenchView = {
    world.follow(view)
    BenchView(view)
  }
}

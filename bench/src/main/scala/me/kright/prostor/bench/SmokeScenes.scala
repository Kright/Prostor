package me.kright.prostor.bench

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.examples.street.{CarBeams, CarModel, buildSquare}
import me.kright.prostor.light.LightGlsl
import me.kright.prostor.view.{Displays, Exposure}
import me.kright.prostor.model.*
import me.kright.prostor.sky.Clouds
import me.kright.prostor.smoke.{Smoke, SmokeKind, SmokeSettings}

import scala.collection.immutable.ArraySeq

/** cars that spin their wheels where they stand and a plane that has flown, so there is as much smoke in each frame */
object SmokeScenes {
  private def smokeOf(app: ProstorApp): Smoke = app.environment match {
    case smoke: Smoke => smoke
    case other => throw new IllegalStateException(s"$other is no smoke")
  }

  /** @param eye null for the seat of the driver */
  private def burnout(name: String, shows: String, eye: Pga3dPoint | Null, displays: Int = 1, isTimed: Boolean = false): BenchScene = {
    val (width, height) = if (displays == 1) (1280, 800) else (2560 * displays, 1440)
    new BenchScene(name, shows, width, height, displays, isTimed = isTimed, environment = _ => new Smoke(BenchSky(height = 0.35, aside = 1.0)))((app, _) => {
      val smoke = smokeOf(app)
      buildSquare(app)
      val model = app.build("car")(CarModel())
      val pose = Placement.at(0, 0, 0, yaw = 0.6).pose
      app.scene.move(model.root, pose)
      smoke.wind = Pga3dVector(0.8, 0, -0.5)
      smoke.body(CarModel.box, CarModel.cabinBox).move(pose, Pga3dVector.zero)
      val tyres = CarModel.wheels.filter(!_.isFront).map(wheel => (contact = pose.origin + pose.axisX * wheel.x + pose.axisZ * wheel.z, smoke = smoke.source(SmokeKind.tyre)))

      def goOn(seconds: Double): Unit = {
        for (tyre <- tyres) tyre.smoke.emit(tyre.contact + Pga3dVector(0, 0.05, 0), pose.axisZ * -2.5 + Pga3dVector(0, 0.4, 0), amount = 45)
        smoke.advance(seconds)
      }

      for (_ <- 0 until 900) goOn(1.0 / 60)
      val eyes = new AppEye(app)
      val head = if (eye == null) CarModel.seat(pose) else {
        val camera = new FlyingCamera(eye)
        camera.lookAt(Pga3dPoint(0, 1, 0))
        camera.pose
      }
      val views = if (displays == 1) Displays.single(fovY = 0.9, width.toDouble / height) else Displays.fan(ArraySeq(-1.5, -0.5, 0.5, 1.5), fovY = 0.62)
      () => {
        eyes.follow()
        goOn(app.dt)
        BenchView(app.look(head, views))
      }
    })
  }

  /** the lamps of a car that stands aside, over a low layer of smoke */
  private def layer(name: String, by: String, settings: SmokeSettings): BenchScene = new BenchScene(name, s"beams of headlamps in smoke on the ground, by night from 25 m above, $by: straight edges, no squares of the cells", width = 1280, height = 800, isTimed = true,
    environment = _ => new Smoke(BenchSky(height = -0.5, aside = 0.5), LightGlsl.airLight))((app, _) => {
    val smoke = smokeOf(app)
    smoke.settings = settings
    buildSquare(app)
    for (side <- ArraySeq(-0.6, 0.6)) app.lights.add(CarBeams.low, Placement.at(-13, 0.65, -8, yaw = -1.1) * Placement.at(side, 0, 0))
    val sources = ArraySeq.fill(8)(smoke.source(SmokeKind.tyre.copy(rise = 0)))
    for (i <- 0 until 600) {
      for ((source, k) <- sources.zipWithIndex) source.emit(Pga3dPoint(2.4 * k - 8.4, 0.3, 9 * Math.sin(0.02 * i + k)), Pga3dVector.zero, amount = 8)
      smoke.advance(1.0 / 60)
    }
    app.exposure = Exposure.ofEv100(2)
    val view = app.look(Placement.looking(Pga3dPoint(0, 25, -1), Pga3dPoint(0, 0, 0)).pose, fovY = 0.7)
    () => BenchView(view)
  })

  /** m/s */
  private val planeSpeed = 100.0
  private val trail = SmokeKind(radius = 0.4, rise = 0, spread = 0.3, life = 10, billows = 0.9, fineness = 0.25, turbulence = 0.2)

  /** Behind a plane that flew straight, then a loop of 344 m, then straight on.
   *
   * @param at m of its way, which begins at 0 */
  private def planeAt(at: Double): Pga3dPoint = {
    val radius = 172.0
    val loop = 2 * Math.PI * radius
    val inLoop = Math.clamp(at - 200, 0.0, loop)
    val angle = inLoop / radius
    Pga3dPoint(at - inLoop + radius * Math.sin(angle), 500 + radius * (1 - Math.cos(angle)), 0.1 * at)
  }

  /** @param eye from the plane */
  private def planeTrail(name: String, shows: String, eye: Pga3dVector, lookBehind: Double, clouds: Clouds | Null, displays: Int): BenchScene = {
    val (width, height) = if (displays == 1) (1280, 800) else (2560 * displays, 1440)
    new BenchScene(name, shows, width, height, displays, isTimed = true, environment = _ => new Smoke(BenchSky(height = 0.5, aside = 1.0, clouds = clouds)))((app, _) => {
      val smoke = smokeOf(app)
      smoke.settings = SmokeSettings(farthest = 1500)
      app.build("ground")(Model(SolidMesh.box("ground", -30000, -10, -30000, 30000, 0, 30000), Material("ground", baseColor = LinearColor(0.12, 0.15, 0.06), roughness = 0.9)))
      val tail = smoke.source(trail)
      val frames = 15 * 60
      for (i <- 0 to frames) {
        tail.emit(planeAt(i * planeSpeed / 60), Pga3dVector.zero, amount = 150)
        smoke.advance(1.0 / 60)
      }
      val way = frames * planeSpeed / 60
      val camera = new FlyingCamera(planeAt(way) + eye)
      camera.lookAt(planeAt(way - lookBehind))
      val eyes = new AppEye(app)
      val views = if (displays == 1) Displays.single(fovY = 0.7, width.toDouble / height) else Displays.row(displays, width = 0.6, height = 0.34, distance = 0.6, turn = 0.9, gap = 0)
      () => {
        eyes.follow()
        BenchView(app.look(camera.pose, views))
      }
    })
  }

  val all: ArraySeq[BenchScene] = ArraySeq(
    planeTrail("smoke-trail", "the trail of a plane from its side, a loop 1 km away: thin and even, no beads, its old end fades", eye = Pga3dVector(-300, -80, -900), lookBehind = 700, clouds = null, displays = 1),
    planeTrail("smoke-trail-along", "the same from behind the plane, back along the trail, clouds before and behind it", eye = Pga3dVector(12, 3, 0), lookBehind = 150, clouds = Clouds(cover = 0.5, base = 550), displays = 3),
    burnout("smoke", "clouds of a car before houses: their light, their shadow on the ground, their edges", Pga3dPoint(3, 2, -14), isTimed = true),
    burnout("smoke-three", "the eye at their edge on three displays, 7680x1440: one map for all, over a seam", Pga3dPoint(-2.5, 1.3, -4), displays = 3, isTimed = true),
    burnout("smoke-mirrors", "from the seat of that car, on three displays: no smoke in the cabin, all of it in the mirrors", eye = null, displays = 3, isTimed = true),
    layer("smoke-above", "by the usual settings", SmokeSettings()), layer("smoke-above-light", "by those of a weak card", SmokeSettings.light))
}

package me.kright.prostor.bench

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.engine.AppEye
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.examples.street.{CarModel, StreetModels}
import me.kright.prostor.view.{Displays, Exposure}
import me.kright.prostor.importer.ModelImport
import me.kright.prostor.light.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.{LodByError, Scene, SceneModel, ShadowCuller, ShadowImage}

import java.lang.foreign.Arena
import java.util.concurrent.ForkJoinPool
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** a car goes round among trees and houses, by day with shadows of the sun and by night with those of street lamps */
object SunScenes {
  /** metres */
  private val round = 40.0
  private val speed = 14.0
  private val cabin = Pga3dAABB(Pga3dPoint(-0.75, 0.25, -1.1), Pga3dPoint(0.75, 1.45, 1.15))

  private val posts = 24
  private val bulb = Lamp(Beam.around(way => 900 * Math.max(-way.y, 0)), LampColor.ofKelvin(2700), reach = 30)

  /** a place on a circle of a radius, looking along it */
  private def along(radius: Double, angle: Double): Placement = Placement.at(radius * Math.cos(angle), 0, radius * Math.sin(angle), yaw = angle)

  /** The app has no `lighting` for the scene of its own, so this one is drawn by the program.
   *
   * @param sunHeight of the sun, radians; street lamps burn while it is under the horizon
   * @param mapScales of lamps, by turns
   * @param look      from the pose of the car to that of the camera */
  private def ring(name: String, shows: String, sunHeight: Double, width: Int, fovY: Double, isBoxed: Boolean, isTimed: Boolean, sunMaps: SunShadows = SunShadows(),
                   ofLamps: LampShadows = LampShadows(), precise: PreciseShadows = PreciseShadows(), mapScales: ArraySeq[Double] = ArraySeq(1))(look: Pga3dMotor => Pga3dMotor): BenchScene =
    new BenchScene(name, shows, width, height = width * 5 / 8, isTimed = isTimed, environment = _ => BenchSky(height = sunHeight, aside = 0.6))((app, models) => {
      import app.given
      given Arena = models.arena
      val scene = app.scope(new Scene(app.glsl, app.environment, app.picture.formats, new LodByError(pixels = 1), lighting = LampLighting))
      scene.prepare(ShadowImage.formats)
      val culler = app.scope(new ShadowCuller(app.glsl))
      val boxes = app.scope(new PreciseBoxes(precise))
      val sun = app.scope(new SunMaps(scene, sunMaps, boxes))
      val bulbs = ArraySeq.tabulate(if (sunHeight < 0) posts else 0) { i =>
        Placement(Pga3dTranslator.addVector(Pga3dVector(0, 6, 0)).geometric(along(round + 4.5, angle = 2 * Math.PI / posts * i).pose))
      }
      val lampMaps = app.scope(new LampMaps(scene, app.scope(new MapRowPlacer(app.glsl)), ofLamps, boxes))
      val lamps = new FrameLamps
      val beam = app.scope(new BeamPictures)(bulb.beam)

      def loaded(model: Model): SceneModel = scene.load(ModelImport.prepare(model, ForkJoinPool.commonPool))

      val ground = SolidMesh.box("ground", Pga3dAABB(Pga3dPoint(-400, -1, -400), Pga3dPoint(400, 0, 400)))
      scene.add(loaded(Model(ground, Material("asphalt", baseColor = LinearColor(0.15, 0.15, 0.15), roughness = 0.9))), Placement.id)
      val trees = ArraySeq.tabulate(60)(i => along(if (i % 2 == 0) round - 6 else round + 6, angle = Math.PI / 30 * i))
      scene.add(loaded(StreetModels.tree(new Random(1))), FlatArray.from(trees))
      val houses = ArraySeq.tabulate(12)(i => along(round + 22, angle = Math.PI / 6 * i))
      scene.add(loaded(StreetModels.house(windows = 4, floors = 3, LinearColor(0.7, 0.6, 0.45))), FlatArray.from(houses))
      val car = scene.add(loaded(CarModel()), Placement.id)

      if (bulbs.nonEmpty) {
        val post = SolidMesh.box("post", Pga3dAABB(Pga3dPoint(-0.07, -6, -0.07), Pga3dPoint(0.07, 0.4, 0.07)))
        scene.add(loaded(Model(post, Material("post", baseColor = LinearColor(0.1, 0.1, 0.1)))), FlatArray.from(bulbs.map(_ * Placement.at(0.5, 0, 0))))
      }
      for ((place, i) <- bulbs.zipWithIndex) {
        lamps.still.put(i, bulb, place.pose)
        lampMaps.mapScale(i, mapScales(i % mapScales.length))
      }

      // an eye would come to the dark in seconds, and a scene is 8 frames
      if (sunHeight < 0) app.exposure = Exposure.ofEv100(3)
      val eye = if (sunHeight < 0) null else new AppEye(app)
      () => {
        if (eye != null) eye.follow()
        val way = speed * app.time
        val pose = along(round, way / round).pose
        scene.move(car, pose)
        val turn = way / CarModel.wheelRadius
        val roll = Pga3dRotor.rotation(Pga3dVector(0, 1, 0), Pga3dVector(0, Math.cos(turn), Math.sin(turn)))
        for (wheel <- CarModel.wheels) scene.move(car.node(wheel.name), Placement.at(wheel.x, CarModel.wheelRadius, wheel.z).pose.geometric(roll))
        val view = app.look(look(pose), fovY)
        BenchView(view, { list =>
          val seen = scene.select(list, view)
          val maps = culler.begin(list, seen)
          if (isBoxed) boxes.ask(car, cabin)
          sun.plan(list, seen, maps)
          lampMaps.plan(list, seen, lamps, maps)
          culler.cull(list, maps)
          sun.draw(list)
          lampMaps.draw(list)
          sun.write(list, seen)
          lampMaps.write(list, seen)
          lamps.write(list, view, count = bulbs.size, sun = sun, maps = lampMaps)(i => LampRow.of(bulb, beam, bulbs(i), SeenArea.none))
          val draws = scene.prepass(list, seen, app.picture)
          scene.opaque(list, draws, lamps)
          scene.blended(list, draws, lamps)
        })
      }
    })

  private def behind(car: Pga3dMotor): Pga3dMotor = {
    val camera = new FlyingCamera(car.origin - car.axisZ * 5.5 + car.axisX * 2.4 + Pga3dVector(0, 1.7, 0))
    camera.lookAt(car.origin + car.axisZ * 3 + Pga3dVector(0, 0.9, 0))
    camera.pose
  }

  private def fromSeat(car: Pga3dMotor): Pga3dMotor = car.geometric(Placement.at(0.36, 1.2, -0.62).pose)

  val all: ArraySeq[BenchScene] = ArraySeq(
    ring("sun-drive", "a car that takes its shadow along, those of leaves on it and on the road, by a sun that is not high", sunHeight = 0.45,
      width = 960, fovY = 1, isBoxed = false, isTimed = false)(behind),
    ring("sun-cabin", "from its seat: shadows of the pillars in a precise box, those outside by the common maps", sunHeight = 0.7,
      width = 2560, fovY = 1.3, isBoxed = true, isTimed = true)(fromSeat),
    ring("lamps-cabin", "the same by night: street lamps that go by have maps in the precise box", sunHeight = -0.5,
      width = 2560, fovY = 1.3, isBoxed = true, isTimed = true)(fromSeat),
    ring("lamps-cabin-fine", "the same with maps of 4096 for these lamps", sunHeight = -0.5, width = 2560, fovY = 1.3, isBoxed = true, isTimed = true,
      precise = PreciseShadows(megabytes = 128, lampSide = 4096, finestTexel = 0.0007))(fromSeat),
    ring("sun-cabin-set", "the first cabin with levels of 20, 100 and 500 m, wide bands, cheap filters and other biases", sunHeight = 0.7, width = 2560, fovY = 1.3, isBoxed = true, isTimed = true,
      sunMaps = SunShadows(levels = 3, nearest = 20, ratio = 5, band = 0.3, filter = ShadowFilter.Tent5, bias = ShadowBias(texels = 2, slope = 2)),
      precise = PreciseShadows(filter = ShadowFilter.Hardware, bias = ShadowBias(steps = 2)))(fromSeat),
    ring("lamps-cabin-set", "the second: of three lamps one casts no shadow and one has a map twice as fine; cheap filters", sunHeight = -0.5, width = 2560, fovY = 1.3, isBoxed = true, isTimed = true,
      ofLamps = LampShadows(filter = ShadowFilter.Hardware), precise = PreciseShadows(filter = ShadowFilter.Tent5), mapScales = ArraySeq(1, 0, 2))(fromSeat))
}

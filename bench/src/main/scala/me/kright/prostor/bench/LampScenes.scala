package me.kright.prostor.bench

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.engine.{AppEye, AppSettings, EyeSettings}
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.examples.street.LitStreet
import me.kright.prostor.view.{Environment, Exposure}
import me.kright.prostor.light.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.{SceneView, TestShapes}
import me.kright.prostor.smoke.Smoke

import scala.collection.immutable.ArraySeq

/** by night, lit by lamps of a program */
object LampScenes {
  private val rows = 60

  /** two rows of lamps, 8 m from one to the next */
  private def places: ArraySeq[Placement] = ArraySeq.tabulate(2 * rows)(i => Placement.at(if (i % 2 == 0) 5 else -5, 4, 10 + 8 * (i / 2), scale = 0.12))

  private def night: Environment = BenchSky(height = -0.5, aside = 0.5)

  private def settings(hasShadows: Boolean): AppSettings = AppSettings(light = if (hasShadows) LightSettings() else LightSettings(lamps = null))

  private def road(name: String, what: String, hasShadows: Boolean, diffuseRoughness: Double = 0): BenchScene = new BenchScene(name, what, settings = settings(hasShadows), environment = _ => night)((app, models) => {
    val scene = app.scene
    val lamp = Lamp(Beam.around(direction => 400 * (0.02 + Math.pow(Math.max(-direction.y, 0), 2))), LampColor.ofKelvin(2200), reach = 25)
    val color = LinearColor(lamp.color.r, lamp.color.g, lamp.color.b)
    val bulb = Model(TestShapes.sphere(rings = 8)(using models.arena), Material("lens", baseColor = LinearColor.black, emission = color))
    app.lights.add(lamp, scene.add(scene.load(bulb), FlatArray.from(places)))
    val asphalt = Material("asphalt", baseColor = LinearColor(0.08, 0.08, 0.08), roughness = 0.6, diffuseRoughness = diffuseRoughness)
    val ground = SolidMesh.box("road", Pga3dAABB(Pga3dPoint(-60, -1, -20), Pga3dPoint(60, 0, 600)))(using models.arena)
    scene.add(scene.load(Model(ground, asphalt)), Placement.id)
    val twig = SolidMesh.box("twig", Pga3dAABB(Pga3dPoint(-0.01, 0, -0.01), Pga3dPoint(0.01, 4, 0.01)))(using models.arena)
    scene.add(scene.load(Model(twig, asphalt)), FlatArray.from(ArraySeq.tabulate(20)(i => Placement.at(0.5 + 0.1 * i, 0, 40))))
    if (hasShadows) {
      val post = SolidMesh.box("post", Pga3dAABB(Pga3dPoint(-0.15, 0, -0.15), Pga3dPoint(0.15, 1.8, 0.15)))(using models.arena)
      scene.add(scene.load(Model(post, asphalt)), FlatArray.from(ArraySeq.tabulate(120)(i => Placement.at(-4 + 2.3 * (i % 4), 0, 7 + 4.1 * i))))
    }

    // no eye: its glare would hide the lenses
    app.exposure = Exposure.ofEv100(4)
    val camera = new FlyingCamera(Pga3dPoint(0.3, 1.5, 0))
    camera.lookAt(Pga3dPoint(0.3, 2.2, 30))
    val view = app.look(camera.pose, fovY = 0.7)
    () => BenchView(view)
  })

  private def street(name: String, what: String, hasShadows: Boolean, hasSmoke: Boolean = false, view: SceneView | Null = null, hasLines: Boolean = false): BenchScene = new BenchScene(name, what, width = 1280, height = 800,
    isTimed = view == null && !hasLines, isUsual = view == null, settings = settings(hasShadows), environment = _ => if (hasSmoke) new Smoke(night, LightGlsl.airLight) else night)((app, _) => {
    val lit = new LitStreet(app)
    app.exposure = Exposure.ofEv100(4)
    app.view = view
    app.marks.lamps = hasLines
    for (_ <- 0 until 7 * 240) lit.step(app.input, 1.0 / 240)
    val viewpoint = app.look(lit.seat, fovY = 1.3)
    () => {
      lit.show()
      BenchView(viewpoint)
    }
  })

  /** Candela of a low beam: under a line at the height of the lamp, brightest just under it, wide and faint near by. */
  private def lowBeam(way: Pga3dVector): Double = {
    val (aside, under) = (way.x / way.z, -0.01 - way.y / way.z)
    val lit = Math.clamp(under / 0.012, 0.0, 1.0)
    lit * (24_000 * Math.exp(-Math.pow(aside / 0.17, 2) - under / 0.07) + 3500 * Math.exp(-Math.pow(aside / 0.5, 2) - under / 0.16)) + 30
  }

  /** @param make the beam of each of two headlamps */
  private def headlamps(name: String, what: String)(make: => Beam): BenchScene = new BenchScene(name, what, width = 1920, height = 1080, isTimed = true, environment = _ => night)((app, models) => {
    val scene = app.scene
    val asphalt = Material("asphalt", baseColor = LinearColor(0.08, 0.08, 0.08), roughness = 0.9, diffuseRoughness = 0.9)
    val stone = Material("stone", baseColor = LinearColor(0.4, 0.4, 0.38), roughness = 0.9)

    def add(x: Double, y: Double, z: Double, width: Double, height: Double, depth: Double, material: Material, places: ArraySeq[Placement] = ArraySeq(Placement.id)): Unit = {
      val box = SolidMesh.box("box", Pga3dAABB(Pga3dPoint(x, y, z), Pga3dPoint(x + width, y + height, z + depth)))(using models.arena)
      scene.add(scene.load(Model(box, material)), FlatArray.from(places))
    }

    add(-60, -1, -20, 120, 1, 600, asphalt)
    add(-3.6, 0, 0, 0.3, 0.14, 300, stone)
    add(-8, 0, 0, 4.4, 0.13, 300, asphalt)
    add(2.2, 0, 0, 0.3, 0.14, 1.5, stone, ArraySeq.tabulate(30)(i => Placement.at(0, 0, 8 + 7 * i)))
    add(-0.04, 0, -0.04, 0.08, 1.1, 0.08, stone, ArraySeq.tabulate(40)(i => Placement.at(if (i % 2 == 0) 1.8 else -3.2, 0, 9 + 6 * i)))
    val car = scene.add(scene.load(Model(SolidMesh.box("hood", Pga3dAABB(Pga3dPoint(-0.7, 0.2, 0), Pga3dPoint(0.7, 0.58, 1.8)))(using models.arena), asphalt)), Placement.id)
    val beam = make
    for (side <- Seq(-1, 1)) {
      val lamp = scene.add(Placement.at(0.6 * side, 0.65, 1.85), "lamp", under = car)
      app.lights.add(Lamp(beam, LampColor.ofKelvin(4300), reach = 120), lamp, shinesThrough = car)
    }

    app.exposure = Exposure.ofEv100(3)
    val camera = new FlyingCamera(Pga3dPoint(0.35, 1.25, 0))
    camera.lookAt(Pga3dPoint(0.1, 0.4, 14))
    () => {
      val way = Pga3dTranslator.addVector(Pga3dVector(0, 0, 15 * app.time))
      scene.move(car, way.toMotor)
      BenchView(app.look(way.geometric(camera.pose), fovY = 0.55))
    }
  })

  /** a cutoff as sharp as projector lenses have, 2.6 degrees down */
  private def sharp(way: Pga3dVector): Double = {
    val (aside, under) = (way.x / way.z, -0.045 - way.y / way.z)
    Math.clamp(under / 0.002, 0.0, 1.0) * 20_000 * Math.exp(-Math.pow(aside / 0.35, 2) - under / 0.12)
  }

  /** a lamp 1.2 m over a pale road, whose edge falls 27 m away, or on a wall 6 m away */
  private def fringe(name: String, what: String, ev: Double, wall: Boolean, fovY: Double): BenchScene = new BenchScene(name, what, environment = _ => night)((app, models) => {
    val pale = Material("pale", baseColor = LinearColor(0.5, 0.5, 0.5), roughness = 1)
    val road = Pga3dAABB(Pga3dPoint(-20, -1, -5), Pga3dPoint(20, 0, 90))
    for (box <- if (wall) ArraySeq(road, Pga3dAABB(Pga3dPoint(-20, 0, 6), Pga3dPoint(20, 8, 7))) else ArraySeq(road)) {
      app.scene.add(app.scene.load(Model(SolidMesh.box("box", box)(using models.arena), pale)), Placement.id)
    }
    val lens = new ProjectorLens(sharp)
    app.lights.add(Lamp(Beam.window(lens.candela, left = 0.6, right = 0.6, bottom = 0.4, top = 0.05, columns = 1024, color = lens.color), LampColor.ofKelvin(5000), reach = 60), Placement.at(0, 1.2, 0))
    app.exposure = Exposure.ofEv100(ev)
    val view = app.look(Placement.looking(Pga3dPoint(0, 1.8, -1), if (wall) Pga3dPoint(0, 1, 6) else Pga3dPoint(0, 0, 26)).pose, fovY)
    () => BenchView(view)
  })

  /** degrees from the middle of the nearest of the facets of a ball, and its number */
  private def facet(way: Pga3dVector): (Double, Int) = {
    val (high, turn) = (Math.toDegrees(Math.asin(Math.clamp(way.y, -1.0, 1.0))), Math.toDegrees(Math.atan2(way.x, way.z)) + 180)
    val row = Math.rint(high / 15)
    val inRow = Math.max(1, Math.rint(24 * Math.cos(Math.toRadians(row * 15))))
    val step = 360 / inRow
    val column = Math.rint(turn / step) % inRow
    val aside = Math.abs(turn - column * step)
    (Math.hypot(high - row * 15, Math.min(aside, 360 - aside) * Math.cos(Math.toRadians(high))), (row * 7 + column + 700).toInt)
  }

  private def disco: BenchScene = new BenchScene("disco", "a room under a ball of coloured spots that turns, pillars cast shadows", width = 1280, height = 800, isTimed = true, environment = _ => night)((app, models) => {
    val scene = app.scene
    val pale = Material("pale", baseColor = LinearColor(0.6, 0.6, 0.6), roughness = 0.9)
    def add(x: Double, y: Double, z: Double, width: Double, height: Double, depth: Double): Unit = {
      val box = SolidMesh.box("box", Pga3dAABB(Pga3dPoint(x, y, z), Pga3dPoint(x + width, y + height, z + depth)))(using models.arena)
      scene.add(scene.load(Model(box, pale)), Placement.id)
    }

    add(-6, -1, -6, 12, 1, 12)
    add(-6, 4, -6, 12, 1, 12)
    for ((x, z, width, depth) <- Seq((-7.0, -7.0, 1.0, 14.0), (6.0, -7.0, 1.0, 14.0), (-6.0, 6.0, 12.0, 1.0), (-6.0, -7.0, 12.0, 1.0))) add(x, 0, z, width, 4, depth)
    for ((x, z) <- Seq((-2.5, 2.0), (2.0, 3.0), (0.8, 0.5))) add(x, 0, z, 0.3, 1.8, 0.3)
    val colors = ArraySeq(LampColor.like(1, 0.05, 0.05), LampColor.like(1, 0.6, 0.05), LampColor.like(0.05, 1, 0.1), LampColor.like(0.05, 0.3, 1), LampColor.like(1, 0.1, 0.8), LampColor.white)
    val spots = Beam.around(way => 2 + 300 * Math.clamp(3.6 - facet(way)._1, 0.0, 1.0), side = 513, color = way => colors(facet(way)._2 % colors.length))
    val ball = scene.add(Placement.at(0, 3.2, 2), "ball")
    app.lights.add(Lamp(spots, LampColor.white, reach = 30), ball)
    app.exposure = Exposure.ofEv100(2)
    val view = app.look(Placement.looking(Pga3dPoint(-3, 1.7, -5.5), Pga3dPoint(0.5, 1.6, 4)).pose, fovY = 1.1)
    () => {
      scene.move(ball, Pga3dTranslator.addVector(Pga3dVector(0, 3.2, 2)).geometric(Pga3dRotor.rotation(Pga3dVector(0, 0, 1), Pga3dVector(Math.sin(app.time), 0, Math.cos(app.time)))))
      BenchView(view)
    }
  })

  /** the eye is used to the road before headlamps of its own */
  private def stopLamps: BenchScene = new BenchScene("stop-lamps", "lamps of one colour some hundred times over white, red ones near and far, a green one, a blue one: a lens is lighter than its halo, and none is yellow",
    width = 1280, height = 800, settings = AppSettings(eye = EyeSettings(leastNits = 1)), environment = _ => night)((app, models) => {
    val scene = app.scene
    val asphalt = Material("asphalt", baseColor = LinearColor(0.08, 0.08, 0.08), roughness = 0.9, diffuseRoughness = 0.9)
    val paint = Material("paint", baseColor = LinearColor(0.3, 0.3, 0.32), roughness = 0.4)

    def add(x: Double, y: Double, z: Double, width: Double, height: Double, depth: Double, material: Material): Unit = {
      val box = SolidMesh.box("box", Pga3dAABB(Pga3dPoint(x, y, z), Pga3dPoint(x + width, y + height, z + depth)))(using models.arena)
      scene.add(scene.load(Model(box, material)), Placement.id)
    }

    def glow(color: LinearColor): Material = Material("lens", baseColor = LinearColor.black, emission = color)

    def car(x: Double, z: Double, stop: LinearColor): Unit = {
      add(x - 0.88, 0.25, z, 1.76, 0.7, 4.2, paint)
      add(x - 0.65, 0.95, z + 0.5, 1.3, 0.45, 2, paint)
      for (side <- Seq(-1, 1)) add(x + 0.62 * side - 0.18, 0.66, z - 0.02, 0.36, 0.14, 0.03, glow(stop))
      add(x - 0.3, 1.3, z + 0.48, 0.6, 0.03, 0.03, glow(stop))
    }

    add(-60, -1, -20, 120, 1, 600, asphalt)
    car(x = 0.9, z = 9, LinearColor(8000, 240, 0))
    car(x = -2.4, z = 10, LinearColor(8000, 0, 0))
    for (i <- 1 to 4; z = 14.0 + 14 * i) car(x = -(0.02 + 0.028 * i) * z, z, LinearColor(8000, 240, 160))
    add(-3.1, 2.4, 12, 0.2, 0.2, 0.05, glow(LinearColor(0, 8000, 400)))
    add(-4.1, 2.4, 12, 0.2, 0.2, 0.05, glow(LinearColor(100, 300, 8000)))
    app.lights.add(Lamp(Beam.picture(lowBeam, width = 1.4, height = 0.68, columns = 512), LampColor.ofKelvin(4300), reach = 120), Placement.at(0, 0.65, 0))

    val eye = new AppEye(app)
    val camera = new FlyingCamera(Pga3dPoint(0, 1.3, 0))
    camera.lookAt(Pga3dPoint(0, 1.2, 10))
    val view = app.look(camera.pose, fovY = 0.6)
    () => {
      eye.follow()
      BenchView(view)
    }
  })

  val all: ArraySeq[BenchScene] = ArraySeq(
    fringe("beam-fringe", "a low beam on a wall: blue and violet over its edge, yellow under it", ev = 6, wall = true, fovY = 0.35),
    fringe("beam-fringe-road", "the same where it ends on a road", ev = -1, wall = false, fovY = 0.12),
    disco,
    stopLamps,
    headlamps("headlamps", "shadows of posts and kerbs on a dry road by one's own low beams, on the move")(Beam.picture(lowBeam, width = 1.4, height = 0.68, columns = 512)),
    road("road-lamps", "a road lit by lamps, lenses that glow by them, near ones as meshes, far ones as points, some half of each, some behind twigs", hasShadows = false),
    road("road-shadows", "the same with shadows of posts and twigs in the light of all lamps", hasShadows = true),
    road("road-dry", "a road of rough grains, brighter between the eye and a lamp that is behind it", hasShadows = false, diffuseRoughness = 0.9),
    street("mirrors-night", "a car behind, its lamps in the mirrors as points and as lenses, its light on the road there", hasShadows = false),
    street("street-shadows", "the same with shadows of all lamps, in the mirrors too", hasShadows = true),
    street("smoke-night", "the same with smoke on the road: cones under the lanterns, beams of headlamps", hasShadows = true, hasSmoke = true),
    street("street-view-lamps", s"${SceneView.Lamps.title}, in place of light", hasShadows = true, view = SceneView.Lamps),
    street("street-lines-lamps", "lines over it: where the map of each lamp looks, and its side in texels", hasShadows = true, hasLines = true))
}

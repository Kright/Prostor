package me.kright.prostor.examples.islands

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.engine.*
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.{LinearColor, Material, Model, Placement}
import me.kright.prostor.nature.{GroundWindows, Land, Water, Wind}
import me.kright.prostor.scene.{SceneMaterial, ViewKind}
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.view.Viewpoint

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** All that is seen: the things in the scene of the app and their lamps, by the state of the game. */
final class IslandsWorld(app: ProstorApp, sky: EarthSky, ground: Archipelago, race: Race) {
  app.build("land")(GroundMaterial.land(ground.hills, Archipelago.runway))
  private val bottom = new GroundWindows(app, Land.of(ground.hills, water = 0))
  private val wind = new Wind(app, x = 6, z = 3)
  private val sea = new Water(app, bottom, wind)

  private val trees = ArraySeq[Arena ?=> Model](Props.fir(LinearColor(0.028, 0.055, 0.024)), Props.fir(LinearColor(0.040, 0.066, 0.026)),
    Props.oak(LinearColor(0.060, 0.092, 0.022), seed = 1), Props.oak(LinearColor(0.085, 0.100, 0.024), seed = 2), Props.oak(LinearColor(0.120, 0.085, 0.022), seed = 3))
  // in the lacquer they are too small to be seen, and there are more of them than of all else
  for ((tree, places) <- trees.zip(ground.trees(kinds = trees.size, firs = 2))) app.scene.seenIn(app.build("tree", places)(tree).root, ViewKind.Display, ViewKind.Mirror, ViewKind.Shadow)

  private val walls = ArraySeq(LinearColor(0.62, 0.52, 0.38), LinearColor(0.66, 0.62, 0.55), LinearColor(0.50, 0.24, 0.15), LinearColor(0.34, 0.42, 0.46))
  private val houses = walls.indices.map { kind =>
    val places = ground.houses.indices.filter(_ % walls.size == kind).map(ground.houses)
    app.build("house", FlatArray.from(places))(Props.house(walls(kind), floors = 1 + kind % 2))
  }
  private val lanterns = app.build("lantern", FlatArray.from(ground.lanterns))(Props.lantern)
  private val downwards = Beam.around(way => 1500 * MathUtil.smoothStep(0.75, -0.2, way.y))
  private val streetLamps = app.lights.add(Lamp(downwards, LampColor.ofKelvin(2500), reach = 34), lanterns.root, "lamp")

  private val airfield = new Airfield(app, Archipelago.runway)

  private val rings = race.rings.map(ring => app.build("ring", ring.placement)(Props.ring))
  private val ringLamp = app.lights.add(Lamp(Beam.point(9000), LampColor.like(1, 0.45, 0.08), reach = 90), Placement.id)

  private val plane = app.build("plane")(PlaneModel())
  private val lamps = new PlaneLamps(app.lights, plane)

  private val bones = new PlaneBones
  /** where the surfaces of the plane are, some time behind the hands of the pilot */
  private var stick = Stick.rest

  /** those of the plane; the headlight waits for the dusk */
  var areLampsOn = true

  var skin: PlaneSkin = PlaneSkin.Lacquer
  private var shownSkin = PlaneSkin.Lacquer
  /** as they are loaded; empty till another skin is asked for */
  private var lacquers = ArraySeq.empty[(of: SceneMaterial, was: Material)]

  /** @param pose of the plane, between two steps of its flight */
  def show(pose: Pga3dMotor, time: WorldTime): Unit = {
    sky.advance(time.dt, ofStars = time.realDt)
    if (skin != shownSkin && plane.isLoaded) paintPlane()
    // the lamps are lit while the last of the sun is over the sea
    val night = MathUtil.smoothStep(0.084, 0.011, sky.heavens.sun.y)
    streetLamps.factor = night
    val seen = Math.min(1, 1 / app.exposure / 40)
    lamps.show(areLampsOn, night, seen, time.seconds)
    airfield.show(night, seen, time.seconds)
    for (house <- houses if house.isLoaded) app.scene.emit(house.root, 90 * night, house.model.nn.material("window"))

    app.scene.move(plane.root, Placement(pose))
    moveParts(time)
    wind.pace = if (app.dt > 0) time.dt / app.dt else 0
    showRings(time.seconds)
  }

  /** after [[show]] and before the draw */
  def follow(viewpoint: Viewpoint): Unit = {
    bottom.follow(viewpoint)
    sea.follow(viewpoint)
  }

  private def moveParts(time: WorldTime): Unit = {
    stick = stick.approaching(race.flight.stick, time.dt)
    bones.set(stick, propeller = 41 * time.seconds, race.flight.load)
    val gear = race.flight.gear
    if (gear != null) bones.setWheels(gear, steered = Wheel.steering(stick.yaw, race.flight.velocity.norm))
    plane.bend(bones.places)
    moveLight("left light", PlaneBone.LeftWing, side = 1)
    moveLight("right light", PlaneBone.RightWing, side = -1)
  }

  private def moveLight(name: String, wing: PlaneBone, side: Int): Unit = {
    val node = plane.node(name)
    if (node != null) app.scene.move(node, bones.places(wing.ordinal) * PlaneShape.tipLight(side))
  }

  /** they glow alike at noon and at night: by a share of what is white to the eye now */
  private def showRings(seconds: Double): Unit = {
    val white = 1 / app.exposure
    val pulse = 1 + 0.25 * Math.sin(5 * seconds)
    for (i <- rings.indices if rings(i).isLoaded) {
      app.scene.show(rings(i).root, i >= race.passed)
      app.scene.emit(rings(i).root, if (i == race.passed) 16 * pulse * white else 0.25 * white)
    }
    ringLamp.factor = if (race.isWon) 0 else pulse * Math.min(1, white / 400)
    race.next.foreach(ring => ringLamp.place = ring.placement)
  }

  private def paintPlane(): Unit = {
    if (lacquers.isEmpty) lacquers = PlaneSkin.paints.map(plane.model.nn.material(_)).map(paint => (paint, paint.value))
    for (lacquer <- lacquers) app.scene.change(lacquer.of, skin.on(lacquer.was))
    shownSkin = skin
  }
}

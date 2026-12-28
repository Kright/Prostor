package me.kright.prostor.examples.islands

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.light.{Beam, Lamp, LampColor, PlacedLamp}
import me.kright.prostor.model.{LinearColor, Placement}
import me.kright.prostor.scene.SceneNode

import scala.collection.immutable.ArraySeq

/** The strip in the scene of the app, what stands beside it, and its lamps. */
final class Airfield(app: ProstorApp, runway: Runway) {
  app.build("strip", runway.frame)(FieldProps.strip(runway))

  private val toStrip = Math.PI / 2
  private val hangars = ArraySeq((LinearColor(0.20, 0.26, 0.20), -318.0), (LinearColor(0.34, 0.33, 0.30), -285.0)).map((wall, along) => app.build("hangar", runway.at(along, -88, toStrip))(FieldProps.hangar(wall)))
  private val tower = app.build("tower", runway.at(-248, -96, toStrip))(FieldProps.tower)
  app.build("drum", FlatArray.from(ArraySeq((-264.0, -87.0), (-263.2, -87.2), (-263.6, -87.9), (-264.4, -87.8), (-301.4, -86.5), (-301.7, -87.3)).map((along, aside) => runway.at(along, aside))))(FieldProps.drum)
  /** others of its kind, at rest */
  app.build("parked plane", FlatArray.from(ArraySeq((-312.0, -72.0, 1.3), (-279.0, -96.0, 1.57)).map { (along, aside, yaw) =>
    runway.at(along, aside, yaw) * Placement.at(0, 1.01, 0, pitch = PlaneShape.standing)
  }))(PlaneModel())
  private val windsock = app.build("windsock", runway.at(-215, -48))(FieldProps.windsock)

  private val inHangar = hangars.map(it => app.lights.add(Lamp(Beam.cone(candela = 160, inner = 1.2, outer = 1.5), LampColor.ofKelvin(2900), reach = 26), it.root, "lamp"))
  private val ofNight: ArraySeq[PlacedLamp] = {
    val (half, end) = (runway.width / 2 + 1.5, runway.length / 2)
    val edges = for (side <- ArraySeq(-1, 1); i <- 0 to 16) yield runway.at(-end + 25 + (runway.length - 50) * i / 16, side * half)
    val ends = for (yaw <- ArraySeq(0.0, Math.PI); i <- -4 to 4) yield runway.at(0, 0, yaw) * Placement.at(4.5 * i, 0, -end - 2)
    ArraySeq(edges -> Airfield.edge, ends -> Airfield.threshold).map((places, lamp) => add(lamp, app.build("ground lamp", FlatArray.from(places))(FieldProps.groundLamp).root, "lamp"))
  }
  private val slope = {
    val lamps = app.build("slope lamps", runway.at(FieldPilot.touch + Airfield.eyeOverWheels / FieldPilot.slope - runway.length / 2, -runway.width / 2 - 14, Math.PI))(FieldProps.slopeLamps)
    ArraySeq.tabulate(4)(i => add(Airfield.slope(i), lamps.root, s"$i"))
  }

  /** @param night 0 by day, 1 in the dark
   *  @param seen  a share, for an eye that is used to the night */
  def show(night: Double, seen: Double, seconds: Double): Unit = {
    // rooms, seen from the dark, are a little too bright
    val ofRooms = night * Math.sqrt(seen)
    inHangar.foreach(_.factor = ofRooms)
    ofNight.foreach(_.factor = night * seen)
    slope.foreach(_.factor = (1 - 0.7 * night) * seen)
    if (tower.isLoaded) app.scene.emit(tower.root, 20 * ofRooms, tower.model.nn.material("window"))
    val sock = windsock.node("sock")
    if (sock != null) {
      val wind = IslandsGame.clouds.wind
      val swing = 0.12 * Math.sin(1.1 * seconds) + 0.07 * Math.sin(2.7 * seconds)
      app.scene.move(sock, Placement.at(0, 6, 0, yaw = Placement.anglesOf(wind).yaw - runway.yaw + swing, pitch = 0.05 * Math.sin(1.9 * seconds) - 0.12))
    }
  }

  /** they are to be seen and light little: none of them needs a shadow */
  private def add(lamp: Lamp, root: SceneNode, node: String): PlacedLamp = {
    val placed = app.lights.add(lamp, root, node)
    placed.castsShadow = false
    placed
  }
}


object Airfield {
  /** metres: they are seen by the camera behind the plane, so they stand farther than the place where the wheels touch */
  private val eyeOverWheels = 4.5
  private val red = LampColor.like(1, 0.03, 0.02)
  private val white = LampColor.ofKelvin(6000)

  /** most of it goes low over the land, to who is far away */
  private def low(way: Pga3dVector): Double = 100 + 3000 * MathUtil.smoothStep(-0.02, 0.03, way.y) * MathUtil.smoothStep(0.35, 0.1, way.y)

  private val edge = Lamp(Beam.around(low), LampColor.ofKelvin(3000), reach = 9)
  /** green to who comes, red to who has the end of the strip before them */
  private val threshold = Lamp(Beam.around(low, color = way => if (way.z < 0) LampColor.like(0.05, 1, 0.3) else red), LampColor.white, reach = 6)

  /** White from above, red from below. The outer one turns last: on the way down of [[FieldPilot.slope]] two are white and two are red.
   *
   * @param place 0 for the outer one, seen by who comes; −0.2 to 0.35 rad high is where it is seen at all */
  private def slope(place: Int): Lamp = {
    val turns = FieldPilot.slope + 0.006 * (1.5 - place)
    Lamp(Beam.window(way => 15_000 * MathUtil.smoothStep(0.35, 0.25, Math.hypot(way.x, way.y)), left = 0.35, right = 0.35, bottom = -0.05, top = 0.3, columns = 512,
      color = (way: Pga3dVector) => if (Math.atan2(way.y, way.z) > turns) white else red), LampColor.white, reach = 3)
  }
}

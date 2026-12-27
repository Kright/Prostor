package me.kright.prostor.examples.street

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.*
import me.kright.prostor.raytracing.RayMaterial
import me.kright.prostor.scene.{MirrorMaterial, Scene}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** A car made of a few solids, its zero on the ground, its front along +z; each wheel is a node. */
object CarModel {
  val wheelRadius = 0.34
  val wheelBase = 2.7
  /** around the body, without the wheels */
  val box: Pga3dAABB = Pga3dAABB(Pga3dPoint(-0.88, 0.22, -2.17), Pga3dPoint(0.88, 1.42, 2.17))
  /** what is behind the windows */
  val cabinBox: Pga3dAABB = Pga3dAABB(Pga3dPoint(-0.66, 0.86, -1.5), Pga3dPoint(0.66, 1.41, 0.75))
  val wheels: ArraySeq[CarWheel] = ArraySeq(
    CarWheel("wheel_fl", 0.8, wheelBase / 2),
    CarWheel("wheel_fr", -0.8, wheelBase / 2),
    CarWheel("wheel_rl", 0.8, -wheelBase / 2),
    CarWheel("wheel_rr", -0.8, -wheelBase / 2))

  /** the eyes of who sits on the left */
  val driver: Pga3dPoint = Pga3dPoint(0.36, 1.2, -0.15)

  private val paint = RayMaterial(Material("paint", baseColor = LinearColor(0.55, 0.03, 0.02), roughness = 0.25))
  private val glass = RayMaterial(Material("windows", baseColor = LinearColor(0.75, 0.75, 0.75), transmission = 1, roughness = 0.05, doubleSided = true))
  private val plastic = Material("plastic", baseColor = LinearColor(0.02, 0.02, 0.02), roughness = 0.6)
  private val rubber = Material("rubber", baseColor = LinearColor(0.015, 0.015, 0.015), roughness = 0.9)
  private val alloy = Material("alloy", baseColor = LinearColor(0.75, 0.75, 0.77), metallic = 1, roughness = 0.3)
  private val plate = Material("number plate", baseColor = LinearColor(0.8, 0.8, 0.78), roughness = 0.4)
  private val headlight = Material("headlight", baseColor = LinearColor(0.8, 0.8, 0.8), roughness = 0.1, emission = LinearColor(9000, 9000, 8000))
  /** of a door it is cut of a ball, to see more */
  private val doorMirror = MirrorMaterial(Material("door mirror", baseColor = LinearColor(0.75, 0.78, 0.8)), radius = 1.3)
  private val cabinMirror = MirrorMaterial(Material("cabin mirror", baseColor = LinearColor(0.85, 0.85, 0.85)))
  private val brakeLight = Material("brake light", baseColor = LinearColor(0.4, 0.01, 0.01), roughness = 0.2, emission = LinearColor(40000, 700, 500))

  /** what [[driver]] sees by, in a car that stands so */
  def seat(pose: Pga3dMotor): Pga3dMotor = pose.geometric(Pga3dTranslator.addVector(driver.toVectorUnsafe))

  /** @param steer  radians to the right
   * @param rolled radians the wheels have turned forwards */
  def show(scene: Scene, model: LoadedModel, pose: Pga3dMotor, steer: Double, rolled: Double): Unit = {
    scene.move(model.root, pose)
    for (wheel <- wheels) model.turn(wheel.name, yaw = if (wheel.isFront) steer else 0, forwards = rolled)
  }

  def apply()(using Arena): Model = {
    val body = Node("body", parts = ArraySeq(
      MeshPart(alongX("hull", halfWidth = 0.88, atTop = 0.8, (-2.12, 0.42), (-1.95, 0.24), (1.95, 0.22), (2.16, 0.4), (2.12, 0.58), (1.95, 0.7), (0.95, 0.88), (-1.95, 0.94), (-2.1, 0.8)), paint),
      MeshPart(alongX("roof", halfWidth = 0.61, atTop = 0.57, (-1.2, 1.35), (0.2, 1.335), (0.02, 1.41), (-1.0, 1.42)), paint),
      MeshPart(SolidMesh.box("grille", -0.6, 0.36, 2.0, 0.6, 0.52, 2.17), plastic),
      MeshPart(SolidMesh.box("bumper", -0.86, 0.26, -2.17, 0.86, 0.46, -1.95), plastic),
      MeshPart(SolidMesh.box("number plate", -0.26, 0.56, -2.14, 0.26, 0.67, -1.95), plate)))
    // each a node of its own, whose axes are those of its light
    val lamps = ArraySeq("lamp_left" -> 0.65, "lamp_right" -> -0.65).map((name, x) =>
      Node(name, Placement.at(x, 0.61, 2.14), ArraySeq(MeshPart(SolidMesh.box("headlight", -0.15, -0.05, -0.19, 0.15, 0.05, 0), headlight)))) ++
      ArraySeq("brake_left" -> 0.59, "brake_right" -> -0.59).map((name, x) =>
        Node(name, Placement.at(x, 0.72, -2.14, yaw = Math.PI), ArraySeq(MeshPart(SolidMesh.box("brake light", -0.2, -0.06, -0.19, 0.2, 0.06, 0), brakeLight))))
    val windows = Node("windows", parts = panes)
    val cabin = Node("cabin", children = ArraySeq(windows), parts = pillars ++ ArraySeq(
      MeshPart(SolidMesh.box("floor", -0.7, 0.84, -1.6, 0.7, 0.95, 0.9), plastic),
      MeshPart(SolidMesh.box("dashboard", -0.66, 0.95, 0.5, 0.66, 1.0, 0.75), plastic),
      MeshPart(SolidMesh.box("seat", 0.14, 0.95, -0.55, 0.58, 1.24, -0.4), plastic),
      MeshPart(SolidMesh.box("seat", -0.58, 0.95, -0.55, -0.14, 1.24, -0.4), plastic)))
    val arch = MeshPart(SolidMesh.cylinder("arch", wheelRadius + 0.07, length = 0.18, sides = 48), plastic)
    val arches = Node("arches", parts = ArraySeq(arch),
      copies = FlatArray.from(wheels.map(wheel => Placement.at(wheel.x, wheelRadius + 0.02, wheel.z))))
    val tyre = MeshPart(SolidMesh.cylinder("tyre", wheelRadius, length = 0.23, sides = 48), rubber)
    val rim = MeshPart(SolidMesh.cylinder("rim", 0.23, length = 0.24, sides = 48), plastic)
    val spoke = MeshPart(SolidMesh.box("spoke", -0.13, 0.02, -0.025, 0.13, 0.225, 0.025), alloy)
    val spokes = FlatArray.from(ArraySeq.tabulate(5) { i =>
      val angle = 2 * Math.PI * i / 5
      Placement(Pga3dRotor.rotation(Pga3dVector(0, 1, 0), Pga3dVector(0, Math.cos(angle), Math.sin(angle))).toMotor)
    })
    val ofWheels = wheels.map { wheel =>
      Node(wheel.name, Placement.at(wheel.x, wheelRadius, wheel.z), ArraySeq(tyre, rim),
        ArraySeq(Node("spokes", parts = ArraySeq(spoke), copies = spokes)))
    }
    Model(Node("car", children = ArraySeq(body, cabin, arches) ++ lamps ++ mirrors ++ ofWheels))
  }

  /** Each a node that who drives may turn, its glass looks along z. */
  private def mirrors(using Arena): ArraySeq[Node] = ArraySeq(
    mirror("mirror_left", Pga3dPoint(0.9, 1.0, 0.58), towards = Pga3dVector(0.16, -0.05, -1), width = 0.19, height = 0.125, depth = 0.1, doorMirror),
    mirror("mirror_right", Pga3dPoint(-0.9, 1.0, 0.58), towards = Pga3dVector(-0.16, -0.05, -1), width = 0.19, height = 0.125, depth = 0.1, doorMirror),
    mirror("mirror_cabin", Pga3dPoint(0, 1.3, 0.2), towards = Pga3dVector(0, -0.01, -1), width = 0.24, height = 0.065, depth = 0.02, cabinMirror))

  /** @param towards where who sits on the left sees by the middle of the glass */
  private def mirror(name: String, center: Pga3dPoint, towards: Pga3dVector, width: Double, height: Double, depth: Double, silver: Material)
                    (using Arena): Node = {
    val normal = (towards.normalizedByNorm + (driver - center).normalizedByNorm).normalizedByNorm
    val right = Pga3dVector.crossRightHanded(Pga3dVector(0, 1, 0), normal).normalizedByNorm
    val pose = Pga3dTranslator.addVector(center.toVectorUnsafe)
      .geometric(Pga3dRotor.fromAxes(right, Pga3dVector.crossRightHanded(normal, right), normal))
    val (x, y, cut) = (width / 2, height / 2, height / 5)
    val corners = ArraySeq((x, cut - y), (x, y - cut), (x - cut, y), (cut - x, y), (-x, y - cut), (-x, cut - y), (cut - x, -y), (x - cut, -y))
      .map((x, y) => Pga3dPoint(x, y, 0.001))
    Node(name, Placement(pose), parts = ArraySeq(
      MeshPart(SolidMesh.pane(name, corners*), silver),
      MeshPart(SolidMesh.box("housing", -x - 0.008, -y - 0.008, -depth, x + 0.008, y + 0.008, 0), plastic)))
  }

  /** the left window: the top behind, the top before, the lower corner before, the one behind */
  private val left = leftSide(halfWidth = 0.76, atTop = 0.58, ArraySeq((-1.75, 0.9), (1.0, 0.86), (0.12, 1.36), (-1.1, 1.38)))
  private val right = left.map(mirrored)

  /** Each a mesh of its own, for glass is sorted by whole meshes. Their fronts are outside: the back mirrors no sky. */
  private def panes(using Arena): ArraySeq[MeshPart] = ArraySeq(
    MeshPart(SolidMesh.pane("left", left*), glass),
    MeshPart(SolidMesh.pane("right", right.reverse*), glass),
    MeshPart(SolidMesh.pane("front", right(1), right(2), left(2), left(1)), glass),
    MeshPart(SolidMesh.pane("rear", right(3), right(0), left(0), left(3)), glass))

  /** at the corners of the windows, under the roof */
  private def pillars(using Arena): ArraySeq[MeshPart] = {
    for (side <- ArraySeq(left, right); (low, top) <- ArraySeq(2 -> 1, 3 -> 0)) yield {
      MeshPart(SolidMesh.bar("pillar", side(low), side(top), thickness = 0.04), paint)
    }
  }

  /** what is seen from the side, narrower at its top
   *
   * @param outline z and y of its corners, from below to the front */
  private def alongX(name: String, halfWidth: Double, atTop: Double, outline: (Double, Double)*)(using Arena): Mesh = {
    val left = leftSide(halfWidth, atTop, outline.to(ArraySeq))
    SolidMesh.between(name, from = left.map(mirrored), to = left)
  }

  /** @return counter-clockwise for who looks at it from outside */
  private def leftSide(halfWidth: Double, atTop: Double, outline: ArraySeq[(Double, Double)]): ArraySeq[Pga3dPoint] = {
    val low = outline.map(_._2).min
    val high = outline.map(_._2).max
    outline.reverse.map((z, y) => Pga3dPoint(halfWidth + (atTop - halfWidth) * (y - low) / (high - low), y, z))
  }

  private def mirrored(at: Pga3dPoint): Pga3dPoint = Pga3dPoint(-at.x, at.y, at.z)
}

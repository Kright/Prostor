package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.*
import me.kright.prostor.raytracing.RayMaterial

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** A small plane, its nose along +z, its right along −x. What moves is on the bones of [[PlaneBone]], posed by [[PlaneBones]]; the lamps are nodes. */
object PlaneModel {
  def apply()(using Arena): Model = {
    val red = RayMaterial(Material("red paint", baseColor = LinearColor(0.50, 0.035, 0.02), roughness = 0.08))
    val cream = RayMaterial(Material("cream paint", baseColor = LinearColor(0.72, 0.62, 0.44), roughness = 0.08))
    val dark = Material("dark", baseColor = LinearColor(0.025, 0.025, 0.028), roughness = 0.7)
    val metal = RayMaterial(Material("metal", baseColor = LinearColor(0.7, 0.7, 0.72), metallic = 1, roughness = 0.15))
    val glass = RayMaterial(Material("canopy", baseColor = LinearColor(0.02, 0.03, 0.04), roughness = 0.06))
    val blur = Material("blur", MaterialState.Blended, doubleSided = true, baseColor = LinearColor(0.08, 0.08, 0.08), opacity = 0.16, roughness = 0.6)

    val body = SolidMesh.loft("body", ArraySeq(oval(-3.7, 0.05, 0.12, 0.42), oval(-2.6, 0.2, 0.28, 0.3), oval(-1.3, 0.38, 0.46, 0.14), oval(-0.6, 0.45, 0.52, 0.08),
      oval(0.3, 0.485, 0.55, 0.045), oval(1.2, 0.48, 0.52, 0.02)))
    val cowl = SolidMesh.loft("cowl", ArraySeq(oval(1.2, 0.49, 0.53, 0.02), oval(1.7, 0.5, 0.52), oval(2.3, 0.44, 0.44), oval(2.55, 0.33, 0.33)))
    val spinner = SolidMesh.loft("spinner", ArraySeq(oval(2.5, 0.2, 0.2), oval(2.72, 0.16, 0.16), oval(2.88, 0.08, 0.08), oval(2.94, 0, 0)))
    val canopy = SolidMesh.loft("canopy", ArraySeq(oval(-1.7, 0.1, 0.06, 0.55), oval(-1.2, 0.27, 0.36, 0.55), oval(-0.5, 0.34, 0.62, 0.52), oval(0.15, 0.32, 0.5, 0.5), oval(0.7, 0.2, 0.12, 0.48)))
    val blades = SolidMesh.bar("blades", Pga3dPoint(-0.98, 0, 2.62), Pga3dPoint(0.98, 0, 2.62), 0.07)
    // round and all of one colour, so nobody sees whether it turns
    val disc = SolidMesh.pane("disc", (0 until 28).map(i => Pga3dPoint(Math.cos(i * Math.PI / 14), Math.sin(i * Math.PI / 14), 2.64))*)

    def ofSide(side: Int): ArraySeq[MeshPart] = ArraySeq(
      MeshPart(Mesh.joined("wing", creamWing(side)*), cream),
      MeshPart(wing(side, "tip", ArraySeq(PlaneShape.aileron.to, 4.25, PlaneShape.span))(_.whole), red),
      MeshPart(leg(side), metal),
      MeshPart(wheel(PlaneShape.hub(side), PlaneShape.wheelRadius, width = 0.13).onBone(wheelOf(side).ordinal), dark),
      MeshPart(hubcap(side).onBone(wheelOf(side).ordinal), metal))

    // a node of its own: all that is in a node, and below it, is taken for moved when a mesh in it bends
    val propeller = Node("propeller", parts = ArraySeq(MeshPart(blades.onBone(PlaneBone.Propeller.ordinal), dark), MeshPart(disc, blur)))
    Model(Node("plane", children = ArraySeq(propeller, light("left light", PlaneShape.tipLight(side = 1), LinearColor(1, 0.03, 0.02)), light("right light", PlaneShape.tipLight(side = -1), LinearColor(0.02, 1, 0.12)),
      light("tail light", Placement.at(0, 1.66, -3.75), LinearColor(1, 1, 1), radius = 0.035), light("headlight", PlaneShape.headlight, LinearColor(1, 0.93, 0.82), radius = 0.08),
      Node("beam of the headlight", PlaneShape.headlight)),
      parts = ArraySeq(MeshPart(body, red), MeshPart(cowl, cream), MeshPart(spinner, metal), MeshPart(canopy, glass),
        MeshPart(Mesh.joined("fin", fin*), cream), MeshPart(Mesh.joined("tail", (tail(side = 1) ++ tail(side = -1))*), cream)) ++
        ofSide(1) ++ ofSide(-1) ++ tailWheel(dark)))
  }

  /** its lower half goes into the upper one */
  private def leg(side: Int)(using Arena): Mesh = {
    val (top, foot) = (PlaneShape.legTop(side), Pga3dPoint(side * 1.0, -1.0, 0.95))
    val middle = top + (foot - top) * 0.5
    Mesh.joined("leg", onBody(SolidMesh.bar("sleeve", top, middle, 0.09)),
      SolidMesh.bar("rod", middle, foot, 0.09).onBone((if (side > 0) PlaneBone.LeftLeg else PlaneBone.RightLeg).ordinal))
  }

  private def wheelOf(side: Int): PlaneBone = if (side > 0) PlaneBone.LeftWheel else PlaneBone.RightWheel

  private def wheel(hub: Pga3dPoint, radius: Double, width: Double)(using Arena): Mesh = SolidMesh.cylinder("wheel", radius, width, sides = 18).transformed(Placement.at(hub.x, hub.y, hub.z).toMatrix)

  /** a bar across the wheel, by which one sees that it turns */
  private def hubcap(side: Int)(using Arena): Mesh = {
    val hub = PlaneShape.hub(side)
    SolidMesh.box("hubcap", hub.x - 0.07, hub.y - 0.03, hub.z - 0.15, hub.x + 0.07, hub.y + 0.03, hub.z + 0.15)
  }

  private def tailWheel(dark: Material)(using Arena): ArraySeq[MeshPart] = {
    val hub = PlaneShape.tailHub
    val fork = for (side <- Seq(-1, 1)) yield SolidMesh.bar("fork", Pga3dPoint(side * 0.05, 0.3, hub.z + 0.1), Pga3dPoint(side * 0.05, hub.y, hub.z), 0.03)
    ArraySeq(MeshPart(Mesh.joined("fork", fork*).onBone(PlaneBone.TailLeg.ordinal), dark), MeshPart(wheel(hub, PlaneShape.tailWheelRadius, width = 0.06).onBone(PlaneBone.TailWheel.ordinal), dark))
  }

  private def onBody(mesh: Mesh)(using Arena): Mesh = mesh.onBone(PlaneBone.Body.ordinal)

  private def creamWing(side: Int)(using Arena): Seq[Mesh] = {
    val (from, to) = PlaneShape.aileron
    val ofAileron = ArraySeq(from, (from + to) / 2, to)
    val (aileron, ofWing) = if (side > 0) (PlaneBone.LeftAileron, PlaneBone.LeftAileronOfWing) else (PlaneBone.RightAileron, PlaneBone.RightAileronOfWing)
    Seq(wing(side, "wing", ArraySeq(0, from / 2, from))(_.whole), wing(side, "before the aileron", ofAileron)(_.fixed),
      along("aileron", ofAileron)(x => PlaneShape.wing(side * x).moving).onBones(aileron.ordinal, ofWing.ordinal)(point => PlaneBones.shareOfBent(point.x)))
  }

  /** what is bent with the wing */
  private def wing(side: Int, name: String, places: ArraySeq[Double])(outline: WingSection => ArraySeq[Pga3dPoint])(using Arena): Mesh = {
    along(name, places)(x => outline(PlaneShape.wing(side * x)))
      .onBones(PlaneBone.Body.ordinal, (if (side > 0) PlaneBone.LeftWing else PlaneBone.RightWing).ordinal)(point => PlaneBones.shareOfBent(point.x))
  }

  private def tail(side: Int)(using Arena): Seq[Mesh] =
    hinged("tail", PlaneShape.elevator, if (side > 0) PlaneBone.LeftElevator else PlaneBone.RightElevator)(x => PlaneShape.tail(side * x))

  private def fin(using Arena): Seq[Mesh] = hinged("fin", PlaneShape.rudder, PlaneBone.Rudder)(PlaneShape.fin)

  /** whole up to where the part that moves begins, and in two pieces from there on */
  private def hinged(name: String, moving: (from: Double, to: Double), bone: PlaneBone)(section: Double => WingSection)(using Arena): Seq[Mesh] = {
    val places = ArraySeq(moving.from, moving.to)
    Seq(onBody(along(name, ArraySeq(0, moving.from))(section(_).whole)), onBody(along(name, places)(section(_).fixed)), along(name, places)(section(_).moving).onBone(bone.ordinal))
  }

  private def along(name: String, places: ArraySeq[Double])(outline: Double => ArraySeq[Pga3dPoint])(using Arena): Mesh = SolidMesh.loft(name, places.map(outline))

  private def light(name: String, place: Placement, color: LinearColor, radius: Double = 0.06)(using Arena): Node =
    Node(name, place, parts = ArraySeq(MeshPart(SolidMesh.sphere("lens", radius, rings = 6), Material(name, baseColor = color, emission = color))))

  /** an outline across z */
  private def oval(z: Double, halfWidth: Double, halfHeight: Double, y: Double = 0): ArraySeq[Pga3dPoint] = ArraySeq.tabulate(20) { i =>
    val angle = 2 * Math.PI * i / 20
    Pga3dPoint(halfWidth * Math.cos(angle), y + halfHeight * Math.sin(angle), z)
  }
}

package me.kright.prostor.examples.islands

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.nature.Noise

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** What stands on the islands and between them, made by numbers. */
object Props {
  private val glow = Material("glow", baseColor = LinearColor(0.8, 0.75, 0.6), emission = LinearColor(1, 1, 1))
  private val iron = Material("iron", baseColor = LinearColor(0.03, 0.035, 0.035), metallic = 0.6)
  private val bark = Material("bark", baseColor = LinearColor(0.09, 0.065, 0.045), roughness = 0.95, diffuseRoughness = 0.8)
  /** how bright it is, is told by `Scene.emit` */
  private val pane = Material("window", baseColor = LinearColor(0.03, 0.035, 0.04), roughness = 0.1, emission = LinearColor(1.0, 0.55, 0.2))
  private val darkPane = Material("dark window", baseColor = LinearColor(0.03, 0.035, 0.04), roughness = 0.1)

  def fir(green: LinearColor)(using Arena): Model = {
    val needles = Material("needles", baseColor = green, roughness = 0.95, diffuseRoughness = 0.9)
    val tiers = ArraySeq((0.9, 2.5, 5.2), (3.0, 1.95, 7.2), (5.0, 1.35, 9.3), (7.0, 0.8, 11.2))
    Model(Node("fir", parts = MeshPart(SolidMesh.cone("trunk", 0.28, 0.2, -1, 1.5, sides = 6), bark) +:
      tiers.map((y, radius, toY) => MeshPart(SolidMesh.cone("tier", radius, 0, y, toY, sides = 9), needles))))
  }

  /** @param seed of its crown */
  def oak(green: LinearColor, seed: Int)(using Arena): Model = {
    val leaves = Material("leaves", baseColor = green, roughness = 1, diffuseRoughness = 0.9)
    val clumps = ArraySeq(Pga3dPoint(0, 5.6, 0) -> 2.7, Pga3dPoint(1.7, 4.6, 0.6) -> 1.9, Pga3dPoint(-1.5, 4.8, 0.9) -> 1.8, Pga3dPoint(0.2, 4.5, -1.7) -> 1.9)
    Model(Node("oak", parts = MeshPart(SolidMesh.cone("trunk", 0.38, 0.22, -1, 4.4, sides = 7), bark) +:
      clumps.zipWithIndex.map { case ((middle, radius), i) => MeshPart(clump(middle, radius, seed + 5 * i), leaves) }))
  }

  /** a ball that did not grow even */
  private def clump(middle: Pga3dPoint, radius: Double, seed: Int)(using Arena): Mesh = {
    val (rings, sides) = (7, 11)
    SolidMesh.loft("clump", ArraySeq.tabulate(rings + 1, sides) { (ring, side) =>
      val (up, around) = (Math.PI * ring / rings, 2 * Math.PI * (side + 0.5 * ring) / sides)
      val isPole = ring == 0 || ring == rings
      val far = radius * (1 + (if (isPole) 0 else 0.16 * Noise.value(side * 1.7 + seed, ring * 1.3)))
      val aside = if (isPole) 0 else Math.sin(up)
      middle + Pga3dVector(aside * Math.cos(around), -0.85 * Math.cos(up), aside * Math.sin(around)) * far
    })
  }

  def house(wall: LinearColor, floors: Int)(using Arena): Model = {
    val (half, deep, height) = (4.2, 3.4, 2.9 * floors)
    val walls = Material("walls", baseColor = wall, roughness = 0.95, diffuseRoughness = 0.5)
    val tiles = Material("tiles", baseColor = LinearColor(0.27, 0.075, 0.04), roughness = 0.85, diffuseRoughness = 0.5)
    val stone = Material("stone", baseColor = LinearColor(0.3, 0.28, 0.25), roughness = 0.95, diffuseRoughness = 0.6)
    val door = Material("door", baseColor = LinearColor(0.05, 0.1, 0.13), roughness = 0.6)

    def level(y: Double, x: Double, z: Double): ArraySeq[Pga3dPoint] = ArraySeq(Pga3dPoint(-x, y, z), Pga3dPoint(x, y, z), Pga3dPoint(x, y, -z), Pga3dPoint(-x, y, -z))

    val windows = for (floor <- 0 until floors; x <- Seq(-2.7, -0.9, 0.9, 2.7); side <- Seq(-1, 1) if !(floor == 0 && side == 1 && x == 0.9)) yield {
      val y = 1.0 + 2.9 * floor
      MeshPart(SolidMesh.box("window", x - 0.45, y, side * deep - 0.04, x + 0.45, y + 1.25, side * deep + 0.04), if ((x * 10 + floor * 7 + side).toInt % 3 == 0) darkPane else pane)
    }
    Model(Node("house", parts = ArraySeq(
      MeshPart(SolidMesh.box("walls", -half, 0, -deep, half, height, deep), walls),
      MeshPart(SolidMesh.box("plinth", -half - 0.1, -3, -deep - 0.1, half + 0.1, 0.45, deep + 0.1), stone),
      MeshPart(SolidMesh.between("roof", level(height, half + 0.5, deep + 0.6), level(height + 2.6, half + 0.2, 0.05)), tiles),
      MeshPart(SolidMesh.box("chimney", 1.9, height + 0.6, -1.5, 2.6, height + 3.2, -0.8), stone),
      MeshPart(SolidMesh.box("door", 0.45, 0.3, deep - 0.03, 1.35, 2.3, deep + 0.05), door)) ++ windows))
  }

  /** it shines from the node "lamp" */
  def lantern(using Arena): Model = {
    val lamp = Node("lamp", Placement.at(0, 4.3, 0), parts = ArraySeq(MeshPart(SolidMesh.sphere("bulb", radius = 0.22, rings = 8), glow)))
    Model(Node("lantern", children = ArraySeq(lamp), parts = ArraySeq(
      MeshPart(SolidMesh.cone("post", radius = 0.1, toRadius = 0.06, y = -1, toY = 4.1, sides = 8), iron),
      MeshPart(SolidMesh.cone("hat", radius = 0.4, toRadius = 0, y = 4.5, toY = 4.8, sides = 10), iron))))
  }

  /** around +z */
  def ring(using Arena): Model = {
    val outlines = ArraySeq.tabulate(48, 10) { (i, j) =>
      val (angle, around) = (2 * Math.PI * i / 48, 2 * Math.PI * j / 10)
      val far = Ring.radius + 0.55 * Math.cos(around)
      Pga3dPoint(far * Math.cos(angle), far * Math.sin(angle), 0.55 * Math.sin(around))
    }
    Model(SolidMesh.loft("ring", outlines, isRing = true), Material("ring", baseColor = LinearColor(0.5, 0.3, 0.08), roughness = 0.35, emission = LinearColor(1.0, 0.42, 0.06)))
  }
}

package me.kright.prostor.raytracing

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.view.{Camera, ViewGroup, Viewpoint}
import me.kright.prostor.vulkan.VulkanDevice

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** The door mirror of a car in its bowl: 19 cm by 12.5 cm, 0.7 m from the eye, the flank of the car and a bright road in it. */
final class DoorMirror(scene: Scene)(using Arena, VulkanDevice) {
  private val eye = Pga3dPoint(0, 0, 0)
  private val (halfWidth, halfHeight, rim) = (0.095, 0.0625, 0.015)
  private val center = Pga3dPoint(0.5, -0.15, 0.47)
  private val stands: Placement = {
    val normal = ((eye - center).normalizedByNorm + Pga3dVector(0, -0.03, -1).normalizedByNorm).normalizedByNorm
    Placement(Pga3dTranslator.addVector(center.toVectorUnsafe).geometric(Pga3dRotor.rotation(Pga3dVector(0, 0, -1), normal)))
  }
  val viewpoint: Viewpoint = {
    val ahead = (center - eye).normalizedByNorm
    val right = Pga3dVector.crossRightHanded(ahead, Pga3dVector(0, 1, 0)).normalizedByNorm
    val window = Pga3dRectangle(center, right * 0.12, Pga3dVector.crossRightHanded(right, ahead) * 0.08)
    Viewpoint(eye, ArraySeq(ViewGroup(Camera.through(window, eye).copy(near = 0.1), x = 0, y = 0, width = 900, height = 600)))
  }

  box("road", LinearColor(0.8, 0.8, 0.8), Pga3dPoint(-30, -1.3, -80), Pga3dPoint(30, -1.2, 5))
  for (i <- 0 until 12) box(s"post $i", LinearColor(0.1, 0.5, 0.1), Pga3dPoint(0.2 + 0.5 * i, -1.2, -3 - 3 * i), Pga3dPoint(0.3 + 0.5 * i, 1.5, -2.9 - 3 * i))
  box("flank", LinearColor(0.05, 0.05, 0.5), Pga3dPoint(-1, -1.2, -3.5), Pga3dPoint(0.36, 0, 0.2))
  private val bowl = {
    val (x, y, wide, behind) = (halfWidth, halfHeight, 0.006, 0.03)
    val walls = ArraySeq(
      (Pga3dPoint(-x - wide, -y - wide, -rim), Pga3dPoint(-x, y + wide, behind)), (Pga3dPoint(x, -y - wide, -rim), Pga3dPoint(x + wide, y + wide, behind)),
      (Pga3dPoint(-x, -y - wide, -rim), Pga3dPoint(x, -y, behind)), (Pga3dPoint(-x, y, -rim), Pga3dPoint(x, y + wide, behind)),
      (Pga3dPoint(-x, -y, 0.02), Pga3dPoint(x, y, behind)))
    walls.map((from, to) => box("bowl", LinearColor(0.5, 0.01, 0.01), from, to, stands))
  }
  private val silver = scene.load(Model(glassMesh, MirrorMaterial(Material("silver", baseColor = LinearColor.white))))
  private val glass = scene.add(silver, stands)
  scene.mirrors.scale = 1

  private def glassMesh: Mesh = {
    val corners = ArraySeq((1, 1), (-1, 1), (1, -1), (-1, -1))
    Mesh("glass", FlatArray.from(corners.map((x, y) => Pga3dPoint(x * halfWidth, y * halfHeight, 0))), Array(0, 2, 3, 0, 3, 1),
      normals = FlatArray.from(corners.map(_ => Pga3dVector(0, 0, -1))))
  }

  private def box(name: String, color: LinearColor, from: Pga3dPoint, to: Pga3dPoint, at: Placement = Placement.id): SceneNode =
    scene.add(scene.load(Model(SolidMesh.box(name, from.x, from.y, from.z, to.x, to.y, to.z), Material(name, baseColor = color, roughness = 0.9))), at)

  def bend(radius: Double): Unit = {
    val own = silver.parameters("silver", scene.mirrors.materialType)
    scene.change(own, own.value.copy(radiusAcross = radius.toFloat, radiusUp = radius.toFloat))
  }

  /** by a turn of nothing, null for none */
  def clear(clearance: Double | Null): Unit =
    if (clearance == null) scene.mirrors.turn(glass, null) else scene.mirrors.turn(glass, Pga3dRotor.id, clearance)

  /** the bowl stays on the display */
  def reflectBowl(isReflected: Boolean): Unit = bowl.foreach(scene.seenIn(_, (if (isReflected) ViewKind.values.toSeq else Seq(ViewKind.Display))*))
}

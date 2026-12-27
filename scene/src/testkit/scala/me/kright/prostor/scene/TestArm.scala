package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.{BoneStream, Mesh, Placement, SolidMesh}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** A thing that bends: at rest it lies along x from 0 to its length, and each of its bones holds an equal part of it, blended with those beside.
 *
 * @param length metres
 * @param bones  how many, two at least */
final class TestArm(val length: Double, val bones: Int) {
  /** round, with `(rings + 1) * (sides + 1)` vertices and those of its ends */
  def tube(name: String, radius: Double, rings: Int = 40, sides: Int = 16)(using Arena): Mesh = {
    held(SolidMesh.loft(name, ArraySeq.tabulate(rings + 1)(i => circle(sides, radius, Pga3dPoint(length * i / rings, 0, 0)))))
  }

  /** a wire wound around x */
  def coil(name: String, radius: Double, wire: Double, turns: Int)(using Arena): Mesh = {
    val rings = 24 * turns
    held(SolidMesh.loft(name, ArraySeq.tabulate(rings + 1) { i =>
      val turned = Placement.at(length * i / rings, 0, 0, pitch = 2 * Math.PI * turns * i / rings)
      // across the wire is along x and away from it
      ArraySeq.tabulate(8) { k =>
        val angle = 2 * Math.PI * k / 8
        turned(Pga3dPoint(wire * Math.cos(angle), radius + wire * Math.sin(angle), 0))
      }
    }))
  }

  private def circle(sides: Int, radius: Double, center: Pga3dPoint): ArraySeq[Pga3dPoint] = ArraySeq.tabulate(sides) { k =>
    val angle = 2 * Math.PI * k / sides
    Pga3dPoint(center.x, center.y + radius * Math.cos(angle), center.z + radius * Math.sin(angle))
  }

  private def held(mesh: Mesh)(using Arena): Mesh = {
    val shares = BoneStream.allocate(mesh.positions.size)
    for (i <- FastRange(mesh.positions.size)) {
      val place = Math.clamp(mesh.positions.x(i) / length * bones - 0.5, 0.0, bones - 1.0)
      val bone = Math.min(place.toInt, bones - 2)
      shares.set(i, bone, 1 - (place - bone), bone + 1, place - bone)
    }
    new Mesh(mesh.name, mesh.positions, mesh.surface, mesh.hasTangents, mesh.colors, mesh.indices, mesh.lods, bones = shares)
  }

  def rest: FlatArray[Placement] = FlatArray.from(ArraySeq.fill(bones)(Placement.id))

  /** An arc of a circle that begins at zero along x and goes to y.
   *
   * @param angle   radians between the directions of its ends
   * @param stretch how many times longer than at rest */
  def bend(pose: FlatArray[Placement], angle: Double, stretch: Double = 1): Unit = {
    for (bone <- 0 until bones) {
      val middle = length * (bone + 0.5) / bones
      val turned = angle * middle / length
      val radius = if (Math.abs(angle) < 1e-9) Double.PositiveInfinity else length * stretch / angle
      val (x, y) = if (radius.isInfinite) (middle * stretch, 0.0) else (radius * Math.sin(turned), radius * (1 - Math.cos(turned)))
      pose(bone) = Placement.at(x, y, 0, bank = turned) * Placement.at(-middle, 0, 0)
    }
  }
}

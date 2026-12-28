package me.kright.prostor.nature.water

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.Mesh

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** Rings around the eye, which it goes with. Level as far as the ground is drawn, then bent down as the planet is: so the sea ends at the horizon of the sky and not at an edge before it. */
private[nature] object WaterMesh {
  private inline val sides = 96
  /** metres to which it is level */
  private inline val level = 10_000.0
  private inline val radiusOfEarth = 6_371_000.0
  private val radii = ArraySeq.iterate(level, 24)(_ * 1.18)

  def apply()(using Arena): Mesh = {
    val rings = radii.map { radius =>
      val beyond = radius - level
      ArraySeq.tabulate(sides) { i =>
        val turn = i * 2 * Math.PI / sides
        Pga3dPoint(radius * Math.cos(turn), -beyond * beyond / (2 * radiusOfEarth), radius * Math.sin(turn))
      }
    }
    val places = Pga3dPoint(0, 0, 0) +: rings.flatten
    val triangles = Array.newBuilder[Int]
    for (i <- 0 until sides) {
      val next = (i + 1) % sides
      triangles ++= Array(0, 1 + next, 1 + i)
      for (ring <- 0 until radii.size - 1) {
        val (near, far) = (1 + ring * sides, 1 + (ring + 1) * sides)
        triangles ++= Array(near + i, near + next, far + next, near + i, far + next, far + i)
      }
    }
    Mesh("water", FlatArray.from(places), triangles.result(), normals = FlatArray.from(places.map(_ => Pga3dVector(0, 1, 0))))
  }
}

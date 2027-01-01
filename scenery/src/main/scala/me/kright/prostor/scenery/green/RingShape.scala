package me.kright.prostor.scenery.green

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{LinearColor, Mesh, Uv}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Limbs and bodies of flat rings over each other, smooth all around. */
private final class RingShape(sides: Int, scale: Double) {
  private val points = ArrayBuffer.empty[Pga3dPoint]
  private val normals = ArrayBuffer.empty[Pga3dVector]
  private val uvs = ArrayBuffer.empty[Uv]
  private val colors = ArrayBuffer.empty[LinearColor]
  private val triangles = ArrayBuffer.empty[Int]

  /** @param x     of the middle, and `z`
   * @param rings from below to above: the height of each, half its width, half its depth */
  def add(paint: WalkerPaint, limb: WalkerLimb, color: LinearColor, x: Double, z: Double, rings: (Double, Double, Double)*): Unit = {
    val first = points.size
    for (((height, halfWidth, halfDepth), k) <- rings.zipWithIndex; i <- 0 until sides) {
      val angle = 2 * Math.PI * (i + 0.5) / sides
      val (below, above) = (rings(Math.max(k - 1, 0)), rings(Math.min(k + 1, rings.size - 1)))
      val slope = (below(1) + below(2) - above(1) - above(2)) / 2 / (above(0) - below(0))
      points += Pga3dPoint(scale * (x + halfWidth * Math.sin(angle)), scale * height, scale * (z + halfDepth * Math.cos(angle)))
      normals += (Pga3dVector(Math.sin(angle) / halfWidth, 0, Math.cos(angle) / halfDepth).normalizedByNorm + Pga3dVector(0, slope, 0)).normalizedByNorm
      uvs += Uv(paint.ordinal, limb.ordinal)
      colors += color
    }
    for (k <- 0 until rings.size - 1; i <- 0 until sides) {
      val (a, b) = (first + k * sides + i, first + k * sides + (i + 1) % sides)
      triangles ++= Array(a, b, b + sides, a, b + sides, a + sides)
    }
    val top = first + (rings.size - 1) * sides
    for (i <- 1 until sides - 1) triangles ++= Array(top, top + i, top + i + 1, first, first + i + 1, first + i)
  }

  def mesh(name: String)(using Arena): Mesh = {
    var i = -1
    Mesh(name, FlatArray.from(points.to(ArraySeq)), triangles.toArray, uvs = FlatArray.from(uvs.to(ArraySeq)), normals = FlatArray.from(normals.to(ArraySeq))).colored { (_, _) =>
      i += 1
      colors(i)
    }
  }
}

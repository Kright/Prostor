package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*

import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq

/** meshes with normals, uv and tangents that are known, and textures of one colour */
object TestShapes {
  /** of radius 1, with the uv of [[SpherePoint]]
   *
   * @param isMirrored u is 1 - u */
  def sphere(isMirrored: Boolean = false, color: LinearColor | Null = null, rings: Int = 64)(using Arena): Mesh = {
    val points = ArraySeq.tabulate((rings + 1) * (2 * rings + 1))(i => SpherePoint(i % (2 * rings + 1) / (2.0 * rings), i / (2 * rings + 1) / rings.toDouble))
    grid("sphere", columns = 2 * rings, rows = rings, isMirrored, color)(
      place = i => points(i).normal.toPointUnsafe,
      normal = points(_).normal,
      alongU = points(_).alongU,
      uv = i => Uv(points(i).u, points(i).v))
  }

  /** A square of `side` metres around zero that looks along -z, u to the right of who looks at it with y up, `tiles` of uv along a side. */
  def wall(side: Double, tiles: Double = 1, cells: Int = 1)(using Arena): Mesh = {
    def share(i: Int): Double = i.toDouble / cells

    grid("wall", cells, cells, isMirrored = false, color = null)(
      place = i => Pga3dPoint((0.5 - share(i % (cells + 1))) * side, (0.5 - share(i / (cells + 1))) * side, 0),
      normal = _ => Pga3dVector(0, 0, -1),
      alongU = _ => Pga3dVector(-1, 0, 0),
      uv = i => Uv(share(i % (cells + 1)) * tiles, share(i / (cells + 1)) * tiles))
  }

  /** rows downwards, columns to the right for who looks at the front */
  private def grid(name: String, columns: Int, rows: Int, isMirrored: Boolean, color: LinearColor | Null)
                  (place: Int => Pga3dPoint, normal: Int => Pga3dVector, alongU: Int => Pga3dVector, uv: Int => Uv)(using Arena): Mesh = {
    val vertices = (columns + 1) * (rows + 1)
    val triangles = Array.tabulate(columns * rows) { cell =>
      val corner = cell / columns * (columns + 1) + cell % columns
      Array(corner, corner + columns + 1, corner + columns + 2, corner, corner + columns + 2, corner + 1)
    }.flatten
    val mesh = Mesh(name, FlatArray.from(Array.tabulate(vertices)(place)), triangles,
      uvs = FlatArray.from(Array.tabulate(vertices) { i =>
        val at = uv(i)
        if (isMirrored) Uv(1 - at.u, at.v) else at
      }),
      normals = FlatArray.from(Array.tabulate(vertices)(normal)))
    for (i <- 0 until vertices) {
      val side = if (isMirrored) -1.0 else 1.0
      mesh.surface.setTangent(i, alongU(i) * side, bitangentSign = side)
    }
    val colors = if (color == null) null else ColorStream.allocate(vertices)
    if (colors != null) for (i <- 0 until vertices) colors.set(i, color.nn, alpha = 1)
    new Mesh(name, mesh.positions, mesh.surface, hasTangents = true, colors, mesh.indices, mesh.lods)
  }

  /** of four bytes */
  def plain(name: String, red: Int, green: Int, blue: Int, alpha: Int = 255, srgb: Boolean = false)(using Arena): Texture = {
    val texel = StreamMemory.allocate(1, 4).copyFrom(MemorySegment.ofArray(Array(red, green, blue, alpha).map(_.toByte)))
    TestParts.texture(new TexelImage(name, 1, 1, TexelFormat.Rgba8, srgb, ArraySeq(texel)))
  }

  /** what a byte of an image of sRGB is */
  def linear(byte: Int): Double = SrgbCurve.toLinear(byte / 255.0)
}

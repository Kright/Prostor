package me.kright.prostor.model

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** What a scene is built of in the rough. Each fills the box of its size and stands on zero, in the middle of its bottom. A round one of unlike width and depth is an oval. */
enum SolidShape derives CanEqual {
  case Box
  /** a wedge: from the ground at -z up to its whole height at +z */
  case Ramp
  case Cylinder
  /** with its point up */
  case Cone
  case Ball

  /** Round ones have as many sides as their size asks for, within 2.5 mm of what is round up to 8 m of a radius. uv are metres, from the lower edge of each side; of a ball from its top.
   *
   * @param size width along x, height, depth along z */
  def mesh(name: String, size: Pga3dVector)(using Arena): Mesh = {
    require(size.x > 0 && size.y > 0 && size.z > 0, s"mesh '$name' is a $this of ${size.x} × ${size.y} × ${size.z} m: all are above 0")
    val (x, y, z) = (size.x / 2, size.y, size.z / 2)

    def at(right: Int, up: Int, front: Int): Pga3dPoint = Pga3dPoint(right * x, up * y, front * z)

    def bottom = ArraySeq(at(-1, 0, -1), at(1, 0, -1), at(1, 0, 1), at(-1, 0, 1))
    def front = ArraySeq(at(-1, 0, 1), at(1, 0, 1), at(1, 1, 1), at(-1, 1, 1))

    this match {
      case Box => SolidMesh.faces(name, ArraySeq(bottom, front,
        ArraySeq(at(1, 0, 1), at(1, 0, -1), at(1, 1, -1), at(1, 1, 1)),
        ArraySeq(at(1, 0, -1), at(-1, 0, -1), at(-1, 1, -1), at(1, 1, -1)),
        ArraySeq(at(-1, 0, -1), at(-1, 0, 1), at(-1, 1, 1), at(-1, 1, -1)),
        ArraySeq(at(-1, 1, 1), at(1, 1, 1), at(1, 1, -1), at(-1, 1, -1))))
      case Ramp => SolidMesh.faces(name, ArraySeq(bottom, front,
        ArraySeq(at(1, 0, 1), at(1, 0, -1), at(1, 1, 1)),
        ArraySeq(at(-1, 0, -1), at(-1, 0, 1), at(-1, 1, 1)),
        ArraySeq(at(1, 0, -1), at(-1, 0, -1), at(-1, 1, 1), at(1, 1, 1))))
      case Cylinder => SolidShape.round(name, size, toShare = 1)
      case Cone => SolidShape.round(name, size, toShare = 0)
      case Ball => SolidMesh.ellipsoid(name, Pga3dVector(x, y / 2, z), Pga3dPoint(0, y / 2, 0), rings = SolidShape.sidesOf(Math.max(Math.max(x, z), y / 2)) / 2)
    }
  }
}


object SolidShape {
  given CanEqual[SolidShape | Null, Null] = CanEqual.derived

  def boxOf(size: Pga3dVector): Pga3dAABB = Pga3dAABB(Pga3dPoint(-size.x / 2, 0, -size.z / 2), Pga3dPoint(size.x / 2, size.y, size.z / 2))

  /** metres between a chord and its arc */
  private inline val coarseness = 0.0025

  private def sidesOf(radius: Double): Int = Math.clamp(8 * Math.ceil(Math.PI * Math.sqrt(radius / (2 * coarseness)) / 8).toInt, 16, 128)

  /** @param toShare of the size of its bottom that its top has: 1, or 0 for a point */
  private def round(name: String, size: Pga3dVector, toShare: Double)(using Arena): Mesh = {
    val (x, y, z) = (size.x / 2, size.y, size.z / 2)
    val sides = sidesOf(Math.max(x, z))
    val columns = sides + 1
    val angles = Array.tabulate(columns)(i => 2 * Math.PI * i / sides)
    val around = angles.map(angle => Pga3dPoint(x * Math.sin(angle), 0, z * Math.cos(angle)))
    val passed = around.sliding(2).map(two => (two(1) - two(0)).norm).scanLeft(0.0)(_ + _).toArray

    val top = around.map(at => Pga3dPoint(at.x * toShare, y, at.z * toShare))
    val outwards = angles.map(angle => Pga3dVector(Math.sin(angle) / x, (1 - toShare) / y, Math.cos(angle) / z).normalizedByNorm)
    val flat = around.map(at => Uv(at.x + x, at.z + z))
    val hasTop = toShare > 0

    def facing(normal: Pga3dVector): Array[Pga3dVector] = Array.fill(columns)(normal)

    val fan = SolidMesh.fan(sides)
    val upright = Array.tabulate(sides)(i => Array(i, i + 1, columns + i + 1) ++ (if (hasTop) Array(i, columns + i + 1, columns + i) else Array.empty[Int])).flatten
    Mesh(name,
      positions = FlatArray.from(around ++ top ++ around ++ (if (hasTop) top else Array.empty[Pga3dPoint])),
      triangles = upright ++ fan.flatMap(t => Array(t(0), t(2), t(1)).map(2 * columns + _)) ++ (if (hasTop) fan.flatMap(_.map(3 * columns + _)) else Array.empty[Int]),
      uvs = FlatArray.from(passed.map(Uv(_, 0)) ++ Array.tabulate(columns)(i => Uv(passed(i), -(top(i) - around(i)).norm)) ++ flat ++ (if (hasTop) flat else Array.empty[Uv])),
      normals = FlatArray.from(outwards ++ outwards ++ facing(Pga3dVector(0, -1, 0)) ++ (if (hasTop) facing(Pga3dVector(0, 1, 0)) else Array.empty[Pga3dVector])))
  }
}

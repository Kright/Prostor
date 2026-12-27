package me.kright.prostor.vulkan

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuStruct, Mat4, Pad}

/** A sphere of a million triangles with waves on it, made of the six sides of a cube. Triangles go in strips 16 quads wide and vertices in
 * the order they are met, as an import would leave them. */
final class BenchmarkMesh {
  private val side = 289
  private val strip = 16
  private val corners = side + 1

  val vertexCount: Int = 6 * corners * corners
  val indexCount: Int = 6 * side * side * 6

  /** of a vertex in the order of the sides, or -1 */
  private val numberOf = Array.fill(vertexCount)(-1)
  private val placeOf = new Array[Int](vertexCount)
  val indices: Array[Int] = {
    var met = 0
    def number(place: Int): Int = {
      if (numberOf(place) < 0) {
        numberOf(place) = met
        placeOf(met) = place
        met += 1
      }
      numberOf(place)
    }

    val quads = for (face <- 0 until 6; first <- 0 until side by strip; v <- 0 until side; u <- first until Math.min(first + strip, side)) yield {
      val corner = (face * corners + v) * corners + u
      Array(corner, corner + 1, corner + corners, corner + corners, corner + 1, corner + corners + 1).map(number)
    }
    quads.toArray.flatten
  }

  def position(vertex: Int): Pga3dVector = {
    val (side, u, v) = parts(vertex)
    val onCube = side match {
      case 0 => Pga3dVector(1, v, -u)
      case 1 => Pga3dVector(-1, v, u)
      case 2 => Pga3dVector(u, 1, -v)
      case 3 => Pga3dVector(u, -1, v)
      case 4 => Pga3dVector(u, v, 1)
      case 5 => Pga3dVector(-u, v, -1)
    }
    val direction = onCube.normalizedByNorm
    direction * (1.0 + 0.02 * Math.sin(20 * direction.x) * Math.sin(20 * direction.y) * Math.sin(20 * direction.z))
  }

  def surface(vertex: Int): BenchmarkSurface = {
    val normal = position(vertex).normalizedByNorm
    val (_, u, v) = parts(vertex)
    BenchmarkSurface(packed(normal.x, normal.y), packed(normal.z, 0), u.toFloat, v.toFloat)
  }

  /** the side of the cube and the place on it, from -1 to 1 */
  private def parts(vertex: Int): (Int, Double, Double) = {
    val place = placeOf(vertex)
    val inside = place % (corners * corners)
    (place / (corners * corners), inside % corners * 2.0 / side - 1, inside / corners * 2.0 / side - 1)
  }

  private def packed(x: Double, y: Double): Int = Math.round(x * 32767).toInt & 0xffff | Math.round(y * 32767).toInt << 16
}


final case class BenchmarkPosition(x: Float, y: Float, z: Float) derives GpuStruct

/** @param xy of the normal, z is in `zw`, as `packSnorm2x16` has them */
final case class BenchmarkSurface(xy: Int, zw: Int, u: Float, v: Float) derives GpuStruct

/** where the vertices of a mesh are, as a scene of many meshes finds them */
final case class BenchmarkPlace(positions: GpuAddress[BenchmarkPosition], surfaces: GpuAddress[BenchmarkSurface]) derives GpuStruct

final case class BenchmarkPush(toClip: Mat4, positions: GpuAddress[BenchmarkPosition], surfaces: GpuAddress[BenchmarkSurface],
                               places: GpuAddress[BenchmarkPlace], pad: Pad[8] = Pad()) derives GpuStruct

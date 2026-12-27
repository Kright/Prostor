package me.kright.prostor.gltf

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.gltf.json.PrimitiveJson
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** One primitive on its way into a mesh. Without normals the specification asks for flat ones: then triangles share no vertices. */
final class GltfPrimitive(json: PrimitiveJson, mode: TriangleMode, uvSet: Int, accessors: GltfAccessors, place: GltfPlace)(using Arena) {
  private val positions = accessors.read(json.attributes("POSITION"), place / "POSITION", "VEC3")
  private val corners = GltfCorners(mode, json.indices.map(accessors.read(_, place / "indices", "SCALAR")).orNull, positions.count, place)
  private val normals = attribute("NORMAL", "VEC3")
  private val tangents = if (normals != null) attribute("TANGENT", "VEC4") else null
  private val uvs = attribute(s"TEXCOORD_$uvSet", "VEC2")
  private val colors = attribute("COLOR_0", "VEC3", "VEC4")

  private val isFlat = normals == null
  private val vertexCount = if (isFlat) corners.size else positions.count

  def toMesh(name: String): Mesh = {
    val positionStream = PositionStream.allocate(vertexCount)
    for (i <- FastRange(vertexCount)) {
      val source = inFile(i)
      positionStream.set(i, positions(source, 0), positions(source, 1), positions(source, 2))
    }

    val indexStream = IndexStream.allocate(corners.size, vertexCount)
    for (i <- FastRange(corners.size)) {
      indexStream(i) = if (isFlat) i else corners(i)
    }

    new Mesh(name, positionStream, surfaceStream(positionStream), hasTangents = tangents != null, colorStream(), indexStream,
      ArraySeq(MeshLod(0, indexStream.size, error = 0.0)))
  }

  private def attribute(semantic: String, types: String*): GltfAccessor | Null =
    json.attributes.get(semantic) match {
      case None => null
      case Some(index) =>
        val result = accessors.read(index, place / semantic, types *)
        if (result.count != positions.count) {
          (place / semantic).refuse(s"${result.name} has ${result.count} elements, POSITION has ${positions.count}")
        }
        result
    }

  /** the vertex of the file that a vertex of the mesh is made from */
  private def inFile(vertex: Int): Int =
    if (isFlat) corners(vertex) else vertex

  private def surfaceStream(points: PositionStream): SurfaceStream = {
    val result = SurfaceStream.allocate(vertexCount)
    if (normals == null) {
      setFlatNormals(points, result)
    } else {
      for (i <- FastRange(vertexCount)) {
        result.setNormal(i, normals(i, 0), normals(i, 1), normals(i, 2))
      }
    }
    if (tangents != null) {
      for (i <- FastRange(vertexCount)) {
        result.setTangent(i, tangents(i, 0), tangents(i, 1), tangents(i, 2), bitangentSign = tangents(i, 3))
      }
    }
    if (uvs != null) {
      for (i <- FastRange(vertexCount)) {
        val source = inFile(i)
        result.setUv(i, uvs(source, 0), uvs(source, 1))
      }
    }
    result
  }

  private def setFlatNormals(points: PositionStream, surface: SurfaceStream): Unit =
    for (triangle <- FastRange(points.size / 3)) {
      val first = 3 * triangle
      val normal = Pga3dVector.crossRightHanded(points(first + 1) - points(first), points(first + 2) - points(first))
      for (side <- FastRange(3)) {
        surface.setNormal(first + side, normal)
      }
    }

  private def colorStream(): ColorStream | Null = {
    if (colors == null) return null

    val result = ColorStream.allocate(vertexCount)
    for (i <- FastRange(vertexCount)) {
      val source = inFile(i)
      result.set(i, LinearColor(colors(source, 0), colors(source, 1), colors(source, 2)),
        alpha = if (colors.width == 4) colors(source, 3) else 1.0)
    }
    result
  }
}

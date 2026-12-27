package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.{IndexStream, PositionStream}
import org.lwjgl.util.meshoptimizer.MeshOptimizer.*

import java.lang.foreign.{Arena, MemorySegment, ValueLayout}
import java.lang.ref.Reference
import scala.collection.immutable.ArraySeq
import scala.util.Using

/**
 * meshoptimizer over segments. A wrong size, a closed arena, memory of the heap are exceptions here; in the native code they would be a crash.
 * What the indices hold is not checked: they come from a `Mesh`, which has done it.
 *
 * A table has an entry for each vertex: its new number, or -1 if no index uses it.
 */
object MeshoptCalls {
  private inline val tangentsOfMikk = 1

  /** of a piece: the native code has tables of this size */
  inline val mostTriangles = 512
  inline val mostVertices = 256

  /** of `meshopt_Meshlet` */
  inline val meshletBytes = 16

  /** of `meshopt_Bounds` */
  inline val boundsBytes = 48

  /** four floats for each index: the tangent, the sign. MikkTSpace for images with v up. `normals` are three floats of unit length. */
  def generateTangents(result: MemorySegment, indices: IndexStream, positions: PositionStream, normals: VertexField, uvs: VertexField): Unit =
    keepingAlive(result, indices.memory, positions.memory, normals.memory, uvs.memory) {
      nmeshopt_generateTangents(
        address(result, 16L * indices.size, "tangents"),
        triangles(indices), indices.size,
        address(VertexField.positions(positions), positions.size), positions.size, PositionStream.stride,
        address(normals, positions.size), normals.stride,
        address(uvs, positions.size), uvs.stride,
        tangentsOfMikk)
    }

  /**
   * Vertices that are equal in all `fields`, byte by byte, get one number.
   *
   * @param indices without them every vertex is used
   * @return how many different vertices there are
   */
  def generateVertexRemap(table: IndexStream, indices: IndexStream | Null, fields: ArraySeq[VertexField]): Int =
    Using.resource(Arena.ofConfined()) { scratch =>
      val structs = scratch.allocate(24L * fields.size, 8)
      for (i <- fields.indices) {
        structs.set(ValueLayout.JAVA_LONG, 24L * i, address(fields(i), table.size))
        structs.set(ValueLayout.JAVA_LONG, 24L * i + 8, fields(i).size)
        structs.set(ValueLayout.JAVA_LONG, 24L * i + 16, fields(i).stride)
      }
      val used = if (indices != null) indices.memory else MemorySegment.NULL
      keepingAlive(fields.map(_.memory) :+ table.memory :+ used *) {
        nmeshopt_generateVertexRemapMulti(
          tableOf(table, table.size),
          if (indices != null) triangles(indices) else 0L,
          if (indices != null) indices.size else table.size,
          table.size, structs.address, fields.size).toInt
      }
    }

  /** Each vertex gets the number of the first one in the same place. */
  def generatePositionRemap(table: IndexStream, positions: PositionStream): Unit =
    keepingAlive(table.memory, positions.memory) {
      nmeshopt_generatePositionRemap(
        tableOf(table, positions.size),
        address(VertexField.positions(positions), positions.size), positions.size, PositionStream.stride)
    }

  /**
   * @param result     as long as `indices`: it is used while the work goes on
   * @param attributes a float for each of `weights`: what a change of it counts beside a move by the longest side of the box
   * @param flags      a byte for each vertex, of `meshopt_SimplifyVertex_`
   * @return how many indices are left
   */
  def simplify(result: IndexStream, indices: IndexStream, positions: PositionStream, attributes: VertexField, weights: ArraySeq[Double],
               flags: MemorySegment, targetIndexCount: Int, options: Int): Int =
    Using.resource(Arena.ofConfined()) { scratch =>
      require(targetIndexCount >= 0 && targetIndexCount <= indices.size, s"$targetIndexCount indices of ${indices.size} are asked for")
      require(attributes.size == 4 * weights.size, s"${attributes.size} bytes of attributes do not match ${weights.size} weights")
      val weightsOfAttributes = scratch.allocateFrom(ValueLayout.JAVA_FLOAT, weights.map(_.toFloat) *)
      keepingAlive(result.memory, indices.memory, positions.memory, attributes.memory, flags) {
        nmeshopt_simplifyWithAttributes(
          tableOf(result, indices.size),
          triangles(indices), indices.size,
          address(VertexField.positions(positions), positions.size), positions.size, PositionStream.stride,
          address(attributes, positions.size), attributes.stride, weightsOfAttributes.address, weights.size,
          address(flags, positions.size, "flags"),
          targetIndexCount, Float.MaxValue, options, 0L).toInt
      }
    }

  /** Triangles that share vertices come one after another. */
  def optimizeVertexCache(result: IndexStream, indices: IndexStream, vertexCount: Int): Unit =
    keepingAlive(result.memory, indices.memory) {
      nmeshopt_optimizeVertexCache(tableOf(result, indices.size), triangles(indices), indices.size, vertexCount)
    }

  /**
   * Numbers the vertices as the indices meet them.
   *
   * @return how many vertices are used
   */
  def optimizeVertexFetchRemap(table: IndexStream, indices: IndexStream): Int =
    keepingAlive(table.memory, indices.memory) {
      nmeshopt_optimizeVertexFetchRemap(tableOf(table, table.size), triangles(indices), indices.size, table.size).toInt
    }

  /** for how many pieces there must be room */
  def meshletsBound(indexCount: Int, limits: MeshletLimits): Int =
    Math.toIntExact(meshopt_buildMeshletsBound(indexCount, limits.vertices, limits.splitTriangles))

  /**
   * Cuts triangles into pieces.
   *
   * @param pieces   gets 4 × i32 for each: where its vertices and its corners begin, how many vertices and triangles it has
   * @param vertices gets the vertices of the pieces; as long as `indices`
   * @param corners  gets a byte for each corner of each triangle: which vertex of its piece; as many as `indices`
   * @return how many pieces there are
   */
  def buildMeshlets(pieces: MemorySegment, vertices: IndexStream, corners: MemorySegment, indices: IndexStream, positions: PositionStream, limits: MeshletLimits): Int =
    keepingAlive(pieces, vertices.memory, corners, indices.memory, positions.memory) {
      nmeshopt_buildMeshletsFlex(
        address(pieces, meshletBytes.toLong * meshletsBound(indices.size, limits), "meshlets"),
        tableOf(vertices, indices.size), address(corners, indices.size, "corners"),
        triangles(indices), indices.size,
        address(VertexField.positions(positions), positions.size), positions.size, PositionStream.stride,
        limits.vertices, limits.splitTriangles, limits.triangles, limits.coneWeight.toFloat, limits.split.toFloat).toInt
    }

  /** The bounds of the triangles of one piece.
   *
   * @param result gets as f32 the centre, the radius, the apex, the axis and the cutoff of a cone, then the axis and the cutoff as 4 × snorm8; all zeros if no
   *               triangle has an area */
  def computeClusterBounds(result: MemorySegment, indices: IndexStream, positions: PositionStream): Unit =
    keepingAlive(result, indices.memory, positions.memory) {
      require(indices.size <= 3 * mostTriangles, s"bounds of ${indices.size / 3} triangles, $mostTriangles are the most")
      nmeshopt_computeClusterBounds(triangles(indices), indices.size,
        address(VertexField.positions(positions), positions.size), positions.size, PositionStream.stride, address(result, boundsBytes, "bounds"))
    }

  /** natives get a bare address, which does not keep a segment of `Arena.ofAuto` alive */
  private inline def keepingAlive[T](segments: MemorySegment*)(inline call: T): T = {
    val result = call
    Reference.reachabilityFence(segments)
    result
  }

  private def triangles(indices: IndexStream): Long = {
    require(indices.size > 0 && indices.size % 3 == 0, s"${indices.size} indices are not whole triangles")
    tableOf(indices, indices.size)
  }

  private def tableOf(stream: IndexStream, count: Int): Long = {
    require(stream.wide, "meshoptimizer takes indices of 32 bits only")
    address(stream.memory, count.toLong * IndexStream.stride(wide = true), "indices")
  }

  private def address(field: VertexField, vertexCount: Int): Long = {
    require(field.holds(vertexCount), s"${field.memory.byteSize} bytes do not hold $vertexCount vertices of ${field.stride} bytes")
    address(field.memory, 0, "vertices")
  }

  private def address(memory: MemorySegment, bytes: Long, what: String): Long = {
    require(memory.isNative, s"$what are on the heap")
    require(memory.scope.isAlive, s"$what are in an arena that is closed")
    require(memory.byteSize >= bytes, s"$what take ${memory.byteSize} bytes, $bytes are needed")
    memory.address
  }
}

package me.kright.prostor.model

import me.kright.arrayview.ArrayView2d
import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dEdge, Pga3dSphere, Pga3dTriangle}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/**
 * Triangles with fronts counter-clockwise, in one to several versions that share the vertices. The memory belongs to an `Arena` of the caller.
 *
 * What is checked here once is relied upon by drivers and native tools: no index is wild, no position infinite, no range outside.
 *
 * @param lods    those that are there, the finest first
 * @param missing null for a whole mesh, as nearly all are
 * @param bones   null for a mesh that does not bend; else [[box]] and [[sphere]] are those at rest, each bone at `Placement.id`
 * @param meshlets null for a mesh that is not cut; one that bends has none, for their bounds would be wrong
 */
final class Mesh(val name: String,
                 val positions: PositionStream,
                 val surface: SurfaceStream,
                 val hasTangents: Boolean,
                 val colors: ColorStream | Null,
                 val indices: IndexStream,
                 val lods: ArraySeq[MeshLod],
                 val missing: MissingVersions | Null = null,
                 val bones: BoneStream | Null = null,
                 val meshlets: Meshlets | Null = null) {
  requireStreams()
  requireLods()
  requireIndices()
  requireMeshlets()

  private val bounds = new VertexBounds
  bounds.find(positions, this)

  /** of the whole mesh, as [[sphere]] is */
  val box: Pga3dAABB = if (missing == null) bounds.box else missing.box

  /** around the centre of the box, up to the farthest vertex */
  val sphere: Pga3dSphere = if (missing == null) bounds.sphere else missing.sphere
  requireWithinWhole()

  /** among those of the whole mesh: the finest that is there */
  def firstLod: Int = if (missing == null) 0 else missing.errors.size

  override def toString: String =
    s"mesh '$name'"

  /** a copy on the heap */
  def triangles(lod: Int): FlatArray[Pga3dTriangle] = {
    val range = lods(lod)
    val result = FlatArray[Pga3dTriangle](range.indexCount / 3)
    for (t <- FastRange(result.size)) {
      val i = range.firstIndex + 3 * t
      result(t) = Pga3dTriangle(positions(indices(i)), positions(indices(i + 1)), positions(indices(i + 2)))
    }
    result
  }

  /** Each once, though the vertices at its ends may differ in all but their places: a wire frame. A copy on the heap. */
  def edges(lod: Int): FlatArray[Pga3dEdge] = {
    val found = mutable.LinkedHashSet[Pga3dEdge]()
    triangles(lod).foreach { triangle =>
      for (edge <- Array(Pga3dEdge(triangle.a, triangle.b), Pga3dEdge(triangle.b, triangle.c), Pga3dEdge(triangle.c, triangle.a))) {
        if (edge.a != edge.b && !found(edge.reversed)) found += edge
      }
    }
    FlatArray.from(found)
  }

  /** Before the mesh gets bones: they take it from where it lies.
   *
   * @param affine 4 × 4; may mirror and shear, but not flatten */
  def transformed(affine: ArrayView2d[Double])(using Arena): Mesh =
    MeshTransformer(affine).transform(this)

  /** The same in colours by place and normal, which multiply that of its material: grass and rock by height and slope. The colours lie in the given arena, all else is shared.
   *
   * @param color of a vertex; each part of it 0 to 1 */
  def colored(color: (Pga3dPoint, Pga3dVector) => LinearColor)(using Arena): Mesh = {
    val made = ColorStream.allocate(positions.size)
    for (i <- FastRange(positions.size)) made.set(i, color(positions(i), surface.normal(i)), alpha = 1)
    new Mesh(name, positions, surface, hasTangents, made, indices, lods, missing, bones, meshlets)
  }

  /** The same, moved whole by one bone. The bones lie in the given arena, all else is shared. */
  def onBone(bone: Int)(using Arena): Mesh = onBones(bone, bone)(_ => 0)

  /** The same between two bones: a spring between its seats, a rod between its joints, a bar that is twisted.
   *
   * @param share of the bone `to`, by the place of a vertex; below 0 is 0 and above 1 is 1, so `point.x / length` will do */
  def onBones(from: Int, to: Int)(share: Pga3dPoint => Double)(using Arena): Mesh = {
    val made = BoneStream.allocate(positions.size)
    for (i <- FastRange(positions.size)) {
      val ofSecond = Math.clamp(share(positions(i)), 0.0, 1.0)
      made.set(i, from, 1 - ofSecond, to, ofSecond)
    }
    new Mesh(name, positions, surface, hasTangents, colors, indices, lods, missing, made)
  }

  private def requireStreams(): Unit = {
    StreamMemory.requireShareable(positions.memory, s"$this, positions")
    StreamMemory.requireShareable(surface.memory, s"$this, surface")
    StreamMemory.requireShareable(indices.memory, s"$this, indices")
    require(positions.size > 0, s"$this has no vertices")
    require(surface.size == positions.size, s"$this has ${positions.size} positions, but surface of ${surface.size} vertices")
    if (colors != null) {
      StreamMemory.requireShareable(colors.memory, s"$this, colors")
      require(colors.size == positions.size, s"$this has ${positions.size} positions, but ${colors.size} colors")
    }
    if (bones != null) requireBones(bones)
  }

  private def requireBones(bones: BoneStream): Unit = {
    StreamMemory.requireShareable(bones.memory, s"$this, bones")
    require(bones.size == positions.size, s"$this has ${positions.size} positions, but bones of ${bones.size} vertices")
    for (i <- FastRange(bones.size)) {
      if (!bones.isWhole(i)) throw IllegalArgumentException(s"$this: the shares of the bones of vertex $i are not 1 together")
    }
  }

  private def requireLods(): Unit = {
    require(lods.nonEmpty, s"$this has no lods")
    require(missing != null || lods(0).error == 0.0, s"$this, lod 0: its error is ${lods(0).error}, not 0")
    require(missing == null || lods(0).error >= missing.errors.last, s"$this: its error is ${lods(0).error}, and ${missing.nn.errors.last} of a finer version")
    for (i <- lods.indices) {
      val lod = lods(i)
      require(lod.firstIndex >= 0 && lod.indexCount > 0 && lod.firstIndex.toLong + lod.indexCount <= indices.size,
        s"$this, lod $i: $lod is empty or outside of ${indices.size} indices")
      require(lod.firstIndex % 3 == 0 && lod.indexCount % 3 == 0, s"$this, lod $i: $lod cuts a triangle")
      require(lod.error.isFinite && (i == 0 || lod.error >= lods(i - 1).error),
        s"$this, lod $i: its error is ${lod.error}, not a number at least that of the lod before")
    }
  }

  private def requireMeshlets(): Unit = if (meshlets != null) {
    require(bones == null, s"$this has bones, so it cannot have meshlets")
    meshlets.requireOf(toString, lods)
  }

  private def requireWithinWhole(): Unit = if (missing != null) {
    for (point <- Seq(bounds.box.min, bounds.box.max)) {
      require(point.x >= box.min.x && point.y >= box.min.y && point.z >= box.min.z && point.x <= box.max.x && point.y <= box.max.y && point.z <= box.max.z,
        s"$this: its vertices reach $point, and the whole mesh lies within $box")
    }
  }

  private def requireIndices(): Unit = {
    val vertexCount = positions.size
    for (i <- FastRange(indices.size)) {
      if (Integer.compareUnsigned(indices(i), vertexCount) >= 0) {
        throw IllegalArgumentException(s"$this: index $i is ${indices(i)}, there are $vertexCount vertices")
      }
    }
  }
}

object Mesh {
  private given CanEqual[FlatArray[?] | Null, Null] = CanEqual.derived

  /** One version, no tangents. Without `normals` each is the mean of the triangles around its vertex, by their areas. */
  def apply(name: String,
            positions: FlatArray[Pga3dPoint],
            triangles: Array[Int],
            uvs: FlatArray[Uv] | Null = null,
            normals: FlatArray[Pga3dVector] | Null = null)(using Arena): Mesh = {
    require(uvs == null || uvs.size == positions.size, s"mesh '$name': ${positions.size} positions, but ${uvs.nn.size} uvs")
    require(normals == null || normals.size == positions.size,
      s"mesh '$name': ${positions.size} positions, but ${normals.nn.size} normals")

    val positionStream = PositionStream.allocate(positions.size)
    positions.foreachWithIndex((point, i) => positionStream(i) = point)

    val indexStream = IndexStream.allocate(triangles.length, positions.size)
    for (i <- FastRange(triangles.length)) {
      indexStream(i) = triangles(i)
    }

    val surface = SurfaceStream.allocate(positions.size)
    if (uvs != null) uvs.foreachWithIndex((uv, i) => surface.setUv(i, uv.u, uv.v))

    val mesh = new Mesh(name, positionStream, surface, hasTangents = false, colors = null, indexStream,
      ArraySeq(MeshLod(0, indexStream.size, error = 0.0)))

    val normalsToSet = if (normals != null) normals else meanNormals(mesh)
    normalsToSet.foreachWithIndex((normal, i) => surface.setNormal(i, normal))
    mesh
  }

  /** Several as one, drawn by one command: the parts of a machine, each on its own bone. Of each its first version; white where only others have colours, without tangents
   * unless all have them. */
  def joined(name: String, meshes: Mesh*)(using Arena): Mesh = new MeshJoiner(name, ArraySeq.from(meshes)).mesh

  /** One mesh of versions that were made apart, the finest first. An import keeps them. Of each its first version is taken; white, tangents and bones as in [[joined]].
   *
   * @param versions each with its error, metres: how far it is seen to be off the first, whose own is 0. By it a scene chooses, unless a node has distances of its own;
   *                 a thousandth of the distance at which it does is a fair guess, for that is about a pixel */
  def ofVersions(name: String, versions: (Mesh, Double)*)(using Arena): Mesh =
    new MeshJoiner(name, ArraySeq.from(versions.map(_._1))).versions(ArraySeq.from(versions.map(_._2)))

  /** not of unit length */
  private def meanNormals(mesh: Mesh): FlatArray[Pga3dVector] = {
    val result = FlatArray[Pga3dVector](mesh.positions.size)
    mesh.triangles(lod = 0).foreachWithIndex { (triangle, t) =>
      val doubleArea = Pga3dVector.crossRightHanded(triangle.ab, triangle.ac)
      for (corner <- FastRange(3)) {
        val vertex = mesh.indices(3 * t + corner)
        result(vertex) = result(vertex) + doubleArea
      }
    }
    result
  }
}

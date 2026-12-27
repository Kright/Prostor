package me.kright.prostor.scene

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.{ImportSettings, ModelImport}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Meshes in pieces: each some triangles that follow one another. That of the importer makes better ones. */
object TestMeshlets {
  /** for `leastMeshlets` of [[Scene]]: small things go by pieces too, though they lose by it */
  inline val least = 2

  /** @param triangles of a piece at most
   * @param isSorted  the triangles go by where they are, so that pieces are small; else they stay in their order */
  def cut(mesh: Mesh, triangles: Int, isSorted: Boolean = true)(using Arena): Mesh = {
    val indices = IndexStream.allocate(mesh.indices.size, if (mesh.indices.wide) Int.MaxValue else mesh.positions.size)
    for (i <- 0 until indices.size) indices(i) = mesh.indices(i)
    if (isSorted) mesh.lods.foreach(sort(mesh, _, indices))

    val firsts = mesh.lods.scanLeft(0)((before, lod) => before + Math.ceilDiv(lod.indexCount, 3 * triangles))
    val pieces = MeshletStream.allocate(firsts.last)
    for ((lod, first) <- mesh.lods.zip(firsts); i <- 0 until Math.ceilDiv(lod.indexCount, 3 * triangles)) {
      val from = lod.firstIndex + 3 * triangles * i
      val count = Math.min(3 * triangles, lod.firstIndex + lod.indexCount - from)
      pieces.setRange(first + i, from, count)
      bound(pieces, first + i, ArraySeq.tabulate(count)(k => mesh.positions(indices(from + k))))
    }
    pieces.measureNarrowest(mesh.positions, indices)
    new Mesh(mesh.name, mesh.positions, mesh.surface, mesh.hasTangents, mesh.colors, indices, mesh.lods, mesh.missing, mesh.bones, new Meshlets(pieces, firsts))
  }

  /** as the import cuts it, with the versions it finds */
  def imported(mesh: Mesh, material: Material)(using Arena): Model = ModelImport.prepare(Model(mesh, material), _.run(), ImportSettings(compress = false, meshlets = true))

  /** all of its meshes that do not bend */
  def cut(model: Model, triangles: Int)(using Arena): Model = {
    val done = mutable.HashMap[Mesh, Mesh]()
    new Model(model.root.mapParts { part =>
      val mesh = if (part.mesh.bones != null) part.mesh else done.getOrElseUpdate(part.mesh, cut(part.mesh, triangles))
      new MeshPart(mesh, part.material, part.use, part.limits)
    }, model.notes)
  }

  private def bound(pieces: MeshletStream, i: Int, corners: ArraySeq[Pga3dPoint]): Unit = {
    val center = middle(corners)
    pieces.setBall(i, center, corners.map(corner => (corner - center).norm).max * (1 + 1e-6))

    val normals = corners.grouped(3).map(three => Pga3dVector.crossRightHanded(three(1) - three(0), three(2) - three(0))).filter(_.norm > 0).map(_.normalizedByNorm).to(ArraySeq)
    val sum = normals.foldLeft(Pga3dVector(0, 0, 0))(_ + _)
    val axis = if (sum.norm > 1e-3) sum.normalizedByNorm else Pga3dVector(0, 0, 1)
    val steps = ArraySeq(axis.x, axis.y, axis.z).map(value => Math.round(value * 127).toByte)
    val rounded = Pga3dVector(steps(0) / 127.0, steps(1) / 127.0, steps(2) / 127.0)
    val least = if (normals.isEmpty) 0.0 else normals.map(_.antiDotI(axis)).min
    // the axis that is kept is not of unit length either
    val cutoff = if (least <= 0.1) 1.0 else Math.sqrt(1 - Math.min(least * least, 1)) + (rounded - axis).norm
    pieces.setCone(i, steps(0), steps(1), steps(2), Math.min(Math.ceil(cutoff * 127), 127).toByte)
  }

  /** along a curve that stays near itself */
  private def sort(mesh: Mesh, lod: MeshLod, into: IndexStream): Unit = {
    val box = mesh.box
    def cell(value: Double, min: Double, max: Double): Int = if (max > min) ((value - min) / (max - min) * 1023).toInt else 0

    val byPlace = ArraySeq.range(lod.firstIndex, lod.firstIndex + lod.indexCount, 3).sortBy { from =>
      val at = middle(ArraySeq.tabulate(3)(k => mesh.positions(mesh.indices(from + k))))
      val cells = ArraySeq(cell(at.x, box.min.x, box.max.x), cell(at.y, box.min.y, box.max.y), cell(at.z, box.min.z, box.max.z))
      (for (bit <- 0 until 10; axis <- 0 until 3) yield (cells(axis) >> bit & 1) << (3 * bit + axis)).sum
    }
    for ((from, i) <- byPlace.zipWithIndex; k <- 0 until 3) into(lod.firstIndex + 3 * i + k) = mesh.indices(from + k)
  }

  private def middle(points: ArraySeq[Pga3dPoint]): Pga3dPoint = {
    def of(value: Pga3dPoint => Double): Double = (points.map(value).min + points.map(value).max) / 2

    Pga3dPoint(of(_.x), of(_.y), of(_.z))
  }
}

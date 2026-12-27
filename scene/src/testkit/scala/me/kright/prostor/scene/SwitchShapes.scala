package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.{ImportSettings, MeshShapes, ModelImport}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import java.util.concurrent.ForkJoinPool
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** What has versions to switch between, told apart by eye. */
object SwitchShapes {
  /** A crown of loose leaves: each version has half of the leaves of the one before, larger by the root of two.
   *
   * @param error metres, of the version after the first; twice as large for each next one */
  def crown(random: Random, count: Int, half: Pga3dVector, leaf: Double, versions: Int, error: Double)(using Arena): Mesh = {
    val finest = StreetShapes.crown(random, count, half, leaf)
    val kept = for (version <- ArraySeq.range(0, versions); square <- 0 until count if square % (1 << version) == 0) yield (version, square)
    val points = kept.flatMap { (version, square) =>
      val corners = ArraySeq.tabulate(4)(corner => finest.positions(4 * square + corner))
      val center = corners(0) + (corners(2) - corners(0)) * 0.5
      corners.map(corner => center + (corner - center) * Math.pow(2, version / 2.0))
    }
    val sources = kept.flatMap((_, square) => ArraySeq.tabulate(4)(4 * square + _))
    val mesh = Mesh("crown of versions", FlatArray.from(points),
      triangles = Array.tabulate(kept.size)(i => Array(0, 1, 2, 0, 2, 3).map(4 * i + _)).flatten,
      uvs = FlatArray.from(sources.map(vertex => Uv(finest.surface.u(vertex), finest.surface.v(vertex)))),
      normals = FlatArray.from(sources.map(finest.surface.normal(_))))
    val counts = ArraySeq.tabulate(versions)(version => 6 * kept.count(_._1 == version))
    MeshShapes.withLods(mesh, counts.zipWithIndex.map { (indices, version) =>
      MeshLod(counts.take(version).sum, indices, if (version == 0) 0 else error * (1 << version - 1))
    }*)
  }

  /** with versions that the import finds */
  def tree(leafCount: Int = 260, compress: Boolean = false)(using Arena): Model = {
    val leaves = Material("leaves", MaterialState.CutOut(0.5), doubleSided = true, roughness = 0.7, baseColorMap = StreetShapes.leaves)
    val bark = Material("bark", baseColor = LinearColor(0.12, 0.09, 0.07), roughness = 0.9)
    val ofLeaves = crown(new Random(1), leafCount, half = Pga3dVector(2.6, 3.2, 2.6), leaf = 0.75, versions = 5, error = 0.04)
    val trunk = MeshShapes.beveledPost(width = 0.4, length = 5, bevel = 0.1, cells = 40)
    prepared(Node("tree", Placement.id, ArraySeq(MeshPart(trunk, bark)),
      ArraySeq(Node("crown", TestScenes.at(0, 5.6, 0), ArraySeq(MeshPart(ofLeaves, leaves)), ArraySeq.empty))), compress)
  }

  /** of a radius near 1, of 20 000 triangles and coarser versions that the import finds */
  def rock(compress: Boolean = false)(using Arena): Model =
    prepared(Node("rock", Placement.id, ArraySeq(MeshPart(lumps(rings = 72), Material("stone", baseColor = LinearColor(0.35, 0.33, 0.3), roughness = 0.8))),
      ArraySeq.empty), compress)

  /** a rock as it was modelled, of `4 * rings * rings` triangles or so */
  def lumps(rings: Int)(using Arena): Mesh = {
    val sphere = MeshShapes.sphere(rings = rings)
    val points = Array.tabulate(sphere.positions.size) { i =>
      val at = sphere.positions(i)
      val lumps = ArraySeq.tabulate(5) { octave =>
        val scale = 1.7 * (1 << octave)
        Math.sin(scale * at.x + 3 * octave) * Math.sin(scale * at.y + 1) * Math.cos(scale * at.z - octave) / (1 << octave)
      }.sum
      Pga3dPoint(0, 0, 0) + (at - Pga3dPoint(0, 0, 0)) * (1 + 0.3 * lumps)
    }
    Mesh("rock", FlatArray.from(points), Array.tabulate(sphere.indices.size)(sphere.indices(_)))
  }

  private def prepared(root: Node, compress: Boolean)(using Arena): Model = {
    ModelImport.prepare(new Model(root, ArraySeq.empty), ForkJoinPool.commonPool, ImportSettings(compress))
  }
}

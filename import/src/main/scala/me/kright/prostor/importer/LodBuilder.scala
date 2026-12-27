package me.kright.prostor.importer

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.importer.leaves.{FoliageBuilder, LeafFinder, LeafMaterial, ShownTriangles, TrialPoses}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/**
 * Gives a mesh simpler versions, each made from the one before with half the triangles; those it had are not looked at.
 *
 * They end before one that saves little, has lost much of the area (foliage goes bald before its error shows it) or lies too far from the first.
 * Where they end for leaves [[FoliageBuilder]] goes on.
 */
object LodBuilder {
  inline val largestShareOfTriangles = 0.85
  inline val smallestShareOfArea = 0.85
  inline val largestErrorToRadius = 0.1

  /**
   * @param seams  places where a neighbour begins, of [[SeamFinder]]: they stay in every version, but for leaves
   * @param leaves what leaves of this mesh are, null if it has none; still they are looked for
   */
  def build(mesh: Mesh, seams: Set[Pga3dPoint] = Set.empty, leaves: LeafMaterial | Null = null, limits: LodLimits = LodLimits.none)(using memory: Arena): Mesh =
    Using.resource(Arena.ofShared()) { scratch =>
      val first = WideIndices.of(mesh, lod = 0)(using scratch)
      val shown = ShownTriangles(mesh, first)
      // a crown with bones keeps its leaves: larger ones made of them would need bones of their own
      val isLeaf: Int => Boolean = if (leaves != null && mesh.bones == null) LeafFinder(shown).holds else _ => false
      val ofLeaves = chosen(first, isLeaf)(using scratch)
      if (leaves == null || ofLeaves.size == 0) {
        joined(mesh, within(limits, simplified(shown, seams)(using scratch)))
      } else {
        val simpler = simplified(ShownTriangles(mesh, ofLeaves), seams, isFoliage = true)(using scratch)
        val foliage = FoliageBuilder(mesh, simpler.last, leaves)
        val ofRest = chosen(first, !isLeaf(_))(using scratch)
        val rest = if (ofRest.size > 0) simplified(ShownTriangles(mesh, ofRest), seams)(using scratch) else ArraySeq(SimplifiedIndices(ofRest, error = 0.0))
        joined(foliage.vertices, within(limits, together(rest, simpler ++ foliage.versions(using scratch))(using scratch)))
      }
    }

  private def within(limits: LodLimits, versions: ArraySeq[SimplifiedIndices]): ArraySeq[SimplifiedIndices] = versions.take(limits.most).takeWhile(_.error <= limits.error)

  /** @param isFoliage nobody sees through where one leaf of thousands has ended: its border is not looked at */
  private def simplified(first: ShownTriangles, seams: Set[Pga3dPoint], isFoliage: Boolean = false)(using Arena): ArraySeq[SimplifiedIndices] = {
    val poses = if (first.mesh.bones != null) TrialPoses(first.mesh).meshes else ArraySeq.empty[Mesh]
    val measures = (first.mesh +: poses).map { mesh =>
      val shown = ShownTriangles(mesh, first.indices)
      LodMeasure(shown, if (isFoliage) null else BorderMeasure.of(shown))
    }
    val simplifier = MeshSimplifier(first.mesh, first.metresPerUv, seams, poses)
    val versions = ArraySeq.newBuilder[SimplifiedIndices]
    var version: SimplifiedIndices | Null = SimplifiedIndices(first.indices, error = 0.0)
    while (version != null) {
      versions += version
      version = simpler(version, simplifier, measures)
    }
    versions.result()
  }

  private def chosen(indices: IndexStream, isChosen: Int => Boolean)(using Arena): IndexStream = {
    val result = WideIndices.allocate(indices.size)
    var count = 0
    for (i <- FastRange(indices.size)) {
      if (isChosen(i / 3)) {
        result(count) = indices(i)
        count += 1
      }
    }
    WideIndices.part(result, first = 0, count)
  }

  /** Versions of two parts of a mesh as those of the whole: the part whose next version has the smaller error takes it. */
  private def together(a: ArraySeq[SimplifiedIndices], b: ArraySeq[SimplifiedIndices])(using Arena): ArraySeq[SimplifiedIndices] = {
    val result = ArrayBuffer(pair(a(0), b(0)))
    var (i, j) = (0, 0)
    while (i + 1 < a.size || j + 1 < b.size) {
      if (j + 1 == b.size || (i + 1 < a.size && a(i + 1).error <= b(j + 1).error)) i += 1 else j += 1
      if (a(i).indices.size + b(j).indices.size <= largestShareOfTriangles * result.last.indices.size) {
        result += pair(a(i), b(j))
      }
    }
    ArraySeq.from(result)
  }

  private def pair(a: SimplifiedIndices, b: SimplifiedIndices)(using Arena): SimplifiedIndices = {
    val indices = WideIndices.allocate(a.indices.size + b.indices.size)
    for (i <- FastRange(a.indices.size)) indices(i) = a.indices(i)
    for (i <- FastRange(b.indices.size)) indices(a.indices.size + i) = b.indices(i)
    SimplifiedIndices(indices, Math.max(a.error, b.error))
  }

  /** @param measures of the mesh at rest, and of one with bones in its [[TrialPoses]] too */
  private def simpler(version: SimplifiedIndices, simplifier: MeshSimplifier, measures: ArraySeq[LodMeasure]): SimplifiedIndices | Null = {
    val indices = simplifier.halved(version.indices)
    if (indices.size == 0 || indices.size > largestShareOfTriangles * version.indices.size) return null

    val shown = measures.map(measure => ShownTriangles(measure.first.mesh, indices))
    if (shown.zip(measures).exists((now, measure) => now.area < smallestShareOfArea * measure.first.area)) return null

    val error = Math.max(version.error, measures.zip(shown).map((measure, now) => measure.error(now)).max)
    if (error > largestErrorToRadius * simplifier.mesh.sphere.r) return null

    SimplifiedIndices(indices, error)
  }

  private def joined(mesh: Mesh, versions: ArraySeq[SimplifiedIndices])(using Arena): Mesh = {
    val firsts = versions.scanLeft(0)((sum, version) => Math.addExact(sum, version.indices.size))
    val indices = IndexStream.allocate(firsts.last, mesh.positions.size)
    val lods = versions.zip(firsts).map { (version, first) =>
      for (i <- FastRange(version.indices.size)) {
        indices(first + i) = version.indices(i)
      }
      MeshLod(first, version.indices.size, version.error)
    }
    new Mesh(mesh.name, mesh.positions, mesh.surface, mesh.hasTangents, mesh.colors, indices, lods, bones = mesh.bones)
  }
}

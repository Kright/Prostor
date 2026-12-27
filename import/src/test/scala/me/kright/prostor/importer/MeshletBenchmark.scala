package me.kright.prostor.importer

import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.importer.leaves.{CutOutMasks, LeafMaterial}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What it costs to cut the meshes of models of glTF, and what the pieces are worth. Arguments: their files. */
object MeshletBenchmark {
  def main(args: Array[String]): Unit = {
    ModelImport.loadNatives()
    println(MeshletLimits.standard)
    println("mesh | triangles, versions | pieces, of version 0 | triangles, vertices a piece | cutoff | turned away, by triangle | misses of a cache of 16, of three cards | ms, with cutting | bytes, with meshlets")
    for (file <- args) Using.resource(Arena.ofShared()) { memory =>
      given Arena = memory
      val parts = ModelAssertions.parts(GltfReader.read(Path.of(file)))
      for ((mesh, ofMesh) <- parts.groupBy(_.mesh).toVector.sortBy(_._1.name)) report(mesh, ofMesh.map(_.material))
    }
  }

  private def report(mesh: Mesh, materials: ArraySeq[Material]): Unit = {
    val leaves = LeafMaterial.of(materials, CutOutMasks())
    val withTangents = materials.exists(_.normalMap != null)
    def prepared(meshlets: MeshletLimits | Null)(using Arena): Mesh = MeshPreparer.prepare(mesh, withTangents, leaves = leaves, meshlets = meshlets)

    def times(rounds: Int): Vector[Vector[Double]] = Vector.fill(rounds)(Vector(null, MeshletLimits.standard).map(limits => milliseconds(prepared(limits))))
    val twice = times(rounds = 2)
    val best = (twice ++ times(rounds = Math.min(10, (3000 / twice.flatten.sum).toInt))).transpose.map(_.min)
    Using.resource(Arena.ofShared()) { memory =>
      given Arena = memory
      val (whole, cut) = (prepared(null), prepared(MeshletLimits.standard))
      val meshlets = cut.meshlets.nn
      val first = WideIndices.of(cut, lod = 0)
      val finest = MeshletFigures(cut.positions, first, new MeshletStream(meshlets.pieces.memory.asSlice(0, meshlets.count(0).toLong * MeshletStream.stride)))
      val away = finest.turnedAway(MeshletFigures.eyesAround(cut))
      def misses(of: Mesh): String = MeshletFigures.missesOfCards(WideIndices.of(of, lod = 0), of.positions.size).map(text(_)).mkString(" ")

      println(s"${mesh.name} | ${first.size / 3}, ${cut.lods.size} | ${meshlets.pieces.size}, ${meshlets.count(0)} | ${text(finest.trianglesOfPiece)}, ${text(finest.verticesOfPiece)} | " +
        s"${text(finest.cutoff)} | ${text(away.pieces)}, ${text(away.triangles)} | ${misses(whole)} -> ${misses(cut)} | ${text(best(0))}, ${text(best(1))} | ${bytesOf(whole)}, ${bytesOf(cut)}")
    }
  }

  private def bytesOf(mesh: Mesh): Long = {
    val folder = Files.createTempDirectory("prostor-meshlets")
    try {
      PackedModel.write(folder.resolve("one"), Model(mesh, Material("one")), key = "", ArraySeq.empty, ImageCache(folder))
      Files.size(folder.resolve("one"))
    } finally TestFolders.delete(folder)
  }

  private def milliseconds(action: Arena ?=> Any): Double = Using.resource(Arena.ofShared()) { memory =>
    val start = System.nanoTime()
    action(using memory)
    (System.nanoTime() - start) / 1e6
  }

  private def text(value: Double): String = String.format(java.util.Locale.ROOT, if (value < 10) "%.3f" else "%.0f", value)
}

package me.kright.prostor.importer

import me.kright.prostor.model.{Mesh, MeshLod}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena

class VertexOrderSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private val before = LodBuilder.build(MeshShapes.terrain(cells = 60, minX = 0, minZ = 0, side = 3, MeshShapes.noisy))
  private val orders = Vector(VertexOrder.order(before), VertexOrder.order(before, MeshletLimits.standard))

  test("each version holds the triangles it had, with their fronts and errors") {
    for (after <- orders; lod <- before.lods.indices) {
      assert(after.lods.size > 3 && after.lods.map(_.error) == before.lods.map(_.error))
      assert(MeshAssertions.cornersOf(after, lod) == MeshAssertions.cornersOf(before, lod))
    }
  }

  test("a coarse version reads a prefix of the vertices, all of them are used, whether it is cut or not") {
    for (after <- orders) {
      val farthest = after.lods.map(indicesOf(after, _).max)
      assert(farthest.head == after.positions.size - 1)
      for (i <- 1 until after.lods.size) {
        assert(farthest(i) < farthest(i - 1))
        assert(farthest(i) + 1 == usedVertices(after, after.lods(i)))
      }
    }
  }

  test("a cache of 16 vertices misses far less than when triangles go at random") {
    val shuffled = shuffledTriangles(before)
    assert(missesPerTriangle(VertexOrder.order(shuffled)) < 0.8)
    assert(missesPerTriangle(VertexOrder.order(shuffled, MeshletLimits.standard)) < 0.85)
    assert(missesPerTriangle(shuffled) > 2.0)
  }

  private def indicesOf(mesh: Mesh, lod: MeshLod): Vector[Int] =
    Vector.tabulate(lod.indexCount)(i => mesh.indices(lod.firstIndex + i))

  private def usedVertices(mesh: Mesh, lod: MeshLod): Int = indicesOf(mesh, lod).distinct.size

  private def shuffledTriangles(mesh: Mesh): Mesh = {
    val triangles = indicesOf(mesh, mesh.lods(0)).grouped(3).toVector
    MeshShapes.withTriangles(mesh, scala.util.Random(3).shuffle(triangles).flatten.toArray)
  }

  private def missesPerTriangle(mesh: Mesh): Double = {
    val cache = scala.collection.mutable.Queue.empty[Int]
    var misses = 0
    for (vertex <- indicesOf(mesh, mesh.lods(0)) if !cache.contains(vertex)) {
      misses += 1
      cache.enqueue(vertex)
      if (cache.size > 16) cache.dequeue()
    }
    misses * 3.0 / mesh.lods(0).indexCount
  }
}

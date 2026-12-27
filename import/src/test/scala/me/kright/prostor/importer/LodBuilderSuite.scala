package me.kright.prostor.importer

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.leaves.ShownTriangles
import me.kright.prostor.model.{ColorStream, LinearColor, Mesh, MeshLod}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.util.Random

class LodBuilderSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private def noisyTerrain(cells: Int): Mesh =
    LodBuilder.build(MeshShapes.terrain(cells, minX = 0, minZ = 0, side = 0.04 * cells, MeshShapes.noisy))

  private lazy val sphere = LodBuilder.build(MeshShapes.sphere(rings = 60))

  test("the first version is the mesh as it was, each next one has about half the triangles and no smaller an error") {
    for (mesh <- Vector(noisyTerrain(cells = 100), sphere)) {
      assert(mesh.lods.size >= 4)
      assert(mesh.lods(0) == MeshLod(0, mesh.lods(0).indexCount, 0.0))
      for (i <- 1 until mesh.lods.size) {
        assert(mesh.lods(i).indexCount <= 0.55 * mesh.lods(i - 1).indexCount)
        assert(mesh.lods(i).error >= mesh.lods(i - 1).error)
      }
    }
  }

  test("errors do not decrease where a version happens to lie closer than the one before, as on many of small rough meshes") {
    val random = Random(5)
    for (_ <- 0 until 300) {
      val heights = Array.fill(100)(0.3 * random.nextDouble())
      val rough = MeshShapes.terrain(cells = 8, minX = 0, minZ = 0, side = 8, (x, z) => heights((10 * Math.round(x) + Math.round(z)).toInt))
      val errors = LodBuilder.build(rough).lods.map(_.error)
      assert(errors == errors.sorted)
    }
  }

  test("the bevels of a post are kept, or their loss is an error of the size of its faces, near to them as the surface may lie") {
    val post = LodBuilder.build(MeshShapes.beveledPost(width = 0.4, length = 8, bevel = 0.01, cells = 8))
    assert(post.lods.size >= 3)
    for (lod <- post.lods.indices) {
      val version = ShownTriangles(post, WideIndices.of(post, lod))
      val turnsOnFaces = for (t <- 0 until version.triangles.size; triangle = version.triangles(t);
                              ofTriangle = Pga3dVector.crossRightHanded(triangle.ab, triangle.ac).normalizedByNorm
                              if Math.max(Math.abs(ofTriangle.x), Math.abs(ofTriangle.z)) > 0.99)
        yield (version.point(t, 1.0 / 3, 1.0 / 3).normal - ofTriangle).norm
      assert(turnsOnFaces.maxOption.getOrElse(0.0) < 0.1 || post.lods(lod).error > 0.05, s"lod $lod of ${post.lods}")
    }
  }

  test("a texture that bends over a flat floor bends in every version, or its error tells") {
    val floor = MeshShapes.terrain(cells = 60, minX = -3, minZ = -3, side = 6, height = (_, _) => 0)
    for (vertex <- 0 until floor.surface.size) {
      floor.surface.setUv(vertex, floor.positions.x(vertex) + bend(floor.positions.z(vertex)), floor.positions.z(vertex))
    }
    val versions = LodBuilder.build(floor)
    assert(versions.lods.size >= 4)
    for (lod <- 1 until versions.lods.size) {
      val version = ShownTriangles(versions, WideIndices.of(versions, lod))
      val moved = Array.tabulate(version.triangles.size) { t =>
        val point = version.point(t, 1.0 / 3, 1.0 / 3)
        Math.abs(point.u - point.place.x - bend(point.place.z))
      }.sorted
      assert(versions.lods(lod).error > 0.5 * moved(moved.length / 2))
    }
    assert(versions.lods(1).error < 0.01)
  }

  private def bend(z: Double): Double = 0.3 * Math.sin(2 * z)

  test("on a sphere of 1 m an error is no more than the triangles sink below it") {
    for (lod <- 1 until sphere.lods.size) {
      val deepest = sphere.triangles(lod).toArray.map(t => 1 - (t.getNearestPoint(origin) - origin).norm).max
      assert(sphere.lods(lod).error > 0.0)
      assert(sphere.lods(lod).error <= deepest + 1e-9)
    }
  }

  test("loose leaves keep 0.85 of their area in every version, and no version is empty") {
    val leaves = LodBuilder.build(MeshShapes.leaves(5000))
    for (lod <- leaves.lods.indices) {
      assert(leaves.lods(lod).indexCount > 0)
      assert(MeshAssertions.areaOf(leaves, lod) >= 0.85 * MeshAssertions.areaOf(leaves, lod = 0))
    }
  }

  test("a flat-shaded sphere gets versions like a smooth one") {
    val flat = LodBuilder.build(MeshShapes.flatShaded(MeshShapes.sphere(rings = 60)))
    assert(flat.lods.size >= sphere.lods.size - 1)
  }

  test("no triangle reaches over a break of uv or over a mirror of tangents, be it all of creases") {
    val brokenUv = VertexMerger.merge(MeshShapes.flatShaded(twoCharts(_ + 10)))
    val mirrored = TangentBuilder.build(MeshShapes.flatShaded(twoCharts(-_)))
    val sidesOfBreak = (vertex: Int) => brokenUv.surface.u(vertex) > 5
    val sidesOfMirror = (vertex: Int) => mirrored.surface.bitangentSign(vertex) > 0

    for ((mesh, side) <- Vector((brokenUv, sidesOfBreak), (mirrored, sidesOfMirror))) {
      val versions = LodBuilder.build(mesh)
      assert(versions.lods.size >= 4)
      for (lod <- versions.lods; corner <- lod.firstIndex until lod.firstIndex + lod.indexCount by 3) {
        val sides = Vector.tabulate(3)(i => side(versions.indices(corner + i)))
        assert(sides.distinct.size == 1)
      }
    }
  }

  test("no triangle reaches over a step of colour, be the mesh all of creases") {
    val sphere = MeshShapes.flatShaded(MeshShapes.sphere(rings = 60))
    val colors = ColorStream.allocate(sphere.positions.size)
    for (vertex <- 0 until colors.size) {
      val middle = (vertex / 3 * 3 until vertex / 3 * 3 + 3).map(sphere.positions.y(_)).sum / 3
      colors.set(vertex, LinearColor(if (Math.floorMod(Math.floor(4 * middle).toInt, 2) == 0) 1 else 0, 0, 0), alpha = 1)
    }
    val striped = LodBuilder.build(VertexMerger.merge(
      new Mesh("striped", sphere.positions, sphere.surface, hasTangents = false, colors, sphere.indices, sphere.lods)))
    assert(striped.lods.size >= 4)
    for (lod <- striped.lods; corner <- lod.firstIndex until lod.firstIndex + lod.indexCount by 3) {
      assert(Vector.tabulate(3)(i => striped.colors.nn.color(striped.indices(corner + i))).distinct.size == 1)
    }
  }

  /** a terrain that breaks at x = 0: `rightU` gives u of what lies to the right */
  private def twoCharts(rightU: Double => Double): Mesh = {
    val height = (x: Double, z: Double) => 0.1 * Math.sin(5 * x + z)
    val left = MeshShapes.terrain(cells = 40, minX = -2, minZ = -1, side = 2, height)
    val right = MeshShapes.terrain(cells = 40, minX = 0, minZ = -1, side = 2, height)
    for (vertex <- 0 until right.surface.size) {
      right.surface.setUv(vertex, rightU(right.surface.u(vertex)), right.surface.v(vertex))
    }
    MeshShapes.joined(left, right)
  }

  private val origin = Pga3dPoint(0, 0, 0)
}

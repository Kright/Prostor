package me.kright.prostor.importer

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.leaves.CrowdedPlaces
import me.kright.prostor.model.*
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

class MeshPreparerSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private def terrain(minX: Double)(using Arena): Mesh =
    MeshShapes.terrain(cells = 50, minX, minZ = 0, side = 2, MeshShapes.noisy)

  test("the result lives in the given arena alone and has tangents only when they are asked for") {
    val (plain, lit) = Using.resource(Arena.ofShared()) { raw =>
      val mesh = terrain(minX = 0)(using raw)
      (MeshPreparer.prepare(mesh, withTangents = false), MeshPreparer.prepare(mesh, withTangents = true))
    }
    assert(!plain.hasTangents && lit.hasTangents)
    assert(plain.lods.size > 3 && lit.lods.size > 3)
    MeshAssertions.assertSound(plain)
    MeshAssertions.assertSound(lit)
  }

  test("tangents and colours of the file are kept") {
    val source = TangentBuilder.build(terrain(minX = 0))
    val colors = ColorStream.allocate(source.positions.size)
    for (vertex <- 0 until colors.size) {
      source.surface.setTangent(vertex, Pga3dVector.z, bitangentSign = -1)
      colors.set(vertex, LinearColor(if (source.positions.x(vertex) > 1) 1 else 0, 0, 0), alpha = 1)
    }
    val mesh = MeshPreparer.prepare(
      new Mesh("painted", source.positions, source.surface, hasTangents = true, colors, source.indices, source.lods), withTangents = true)

    for (vertex <- 0 until mesh.positions.size) {
      assert((mesh.surface.tangent(vertex) - Pga3dVector.z).norm < 1e-4 && mesh.surface.bitangentSign(vertex) == -1.0)
      assert(mesh.colors.nn.color(vertex).r == (if (mesh.positions.x(vertex) > 1) 1.0 else 0.0))
    }
  }

  test("versions of its own are kept with their errors, and get the tangents they lack") {
    val whole = terrain(minX = 0)
    val source = MeshShapes.withLods(whole, MeshLod(0, whole.indices.size, error = 0), MeshLod(300, 1200, error = 0.03), MeshLod(0, 600, error = 7))
    val mesh = MeshPreparer.prepare(source, withTangents = true)

    assert(mesh.hasTangents)
    MeshAssertions.assertSound(mesh)
    assert(mesh.lods.map(lod => (lod.indexCount, lod.error)) == source.lods.map(lod => (lod.indexCount, lod.error)))
    for (lod <- source.lods.indices) {
      assert(triangles(mesh, lod) == triangles(source, lod))
    }
  }

  test("limits cut the versions by their number and by their error, and those of the mesh itself are kept") {
    val source = terrain(minX = 0)
    def made(limits: LodLimits): ArraySeq[MeshLod] = MeshPreparer.prepare(source, withTangents = false, limits = limits).lods

    val all = made(LodLimits.none)
    assert(all.size > 3)
    assert(made(LodLimits(most = 3)).map(lod => (lod.indexCount, lod.error)) == all.take(3).map(lod => (lod.indexCount, lod.error)))
    assert(made(LodLimits(error = all(2).error)).map(_.error) == all.map(_.error).filter(_ <= all(2).error))
    assert(made(LodLimits(most = 1)).size == 1 && made(LodLimits(error = 0)).map(_.error).forall(_ == 0))
    val own = MeshShapes.withLods(source, MeshLod(0, source.indices.size, error = 0), MeshLod(0, 600, error = 7))
    assert(MeshPreparer.prepare(own, withTangents = false, limits = LodLimits(most = 1)).lods.size == 2)
  }

  test("the parts of a model say the limits of their meshes, and the least of those that share one holds") {
    val (first, second) = (terrain(minX = 0), terrain(minX = 100))
    val soil = Material("soil")
    val parts = ArraySeq(MeshPart(first, soil, limits = LodLimits(most = 3)), MeshPart(first, soil, limits = LodLimits(most = 2)), MeshPart(second, soil))
    val prepared = ModelImport.prepare(new Model(Node("land", parts = parts), ArraySeq.empty), (work: Runnable) => work.run()).root.parts
    assert(prepared.map(_.mesh.lods.size).take(2) == ArraySeq(2, 2) && prepared(2).mesh.lods.size > 3)
    intercept[IllegalArgumentException](LodLimits(most = 0))
    intercept[IllegalArgumentException](LodLimits(error = Double.NaN))
  }

  test("parts of one node have the same border where they touch, in every pair of versions") {
    val sources = ArraySeq(terrain(minX = 0), terrain(minX = 2))
    val onSeam = Vector.tabulate(51)(i => terrain(minX = 2).positions(i * 51)).toSet
    val seams = SeamFinder.sharedPlaces(sources)
    assert(seams == onSeam)

    for (source <- sources; withTangents <- Vector(false, true)) {
      val mesh = MeshPreparer.prepare(source, withTangents, seams)
      assert(mesh.lods.size > 3)
      for (lod <- mesh.lods.indices) {
        assert(bordersAlong(mesh, lod, seams) == bordersAlong(source, lod = 0, seams))
      }
    }
  }

  test("a node with one part, or with one mesh twice, has no seams") {
    val mesh = terrain(minX = 0)
    assert(SeamFinder.sharedPlaces(ArraySeq(mesh)).isEmpty)
    assert(SeamFinder.sharedPlaces(ArraySeq(mesh, mesh)).isEmpty)
    assert(SeamFinder.sharedPlaces(ArraySeq(mesh, terrain(minX = 5))).isEmpty)
  }

  test("the same bytes on every run") {
    for (source <- Vector(terrain(minX = 0), MeshShapes.leaves(1000), MeshShapes.flatShaded(MeshShapes.sphere(rings = 30)))) {
      val runs = Vector.fill(3)(MeshPreparer.prepare(source, withTangents = true))
      for (run <- runs.tail) {
        assert(run.lods == runs.head.lods)
        assert(MeshAssertions.bytes(run.positions.memory) == MeshAssertions.bytes(runs.head.positions.memory))
        assert(MeshAssertions.bytes(run.surface.memory) == MeshAssertions.bytes(runs.head.surface.memory))
        assert(MeshAssertions.bytes(run.indices.memory) == MeshAssertions.bytes(runs.head.indices.memory))
      }
    }
  }

  test("too many triangles in one place: the mesh is only merged, which takes no hours") {
    for (fan <- Vector(MeshShapes.fan(1_000_000), MeshShapes.manyColored(MeshShapes.flatShaded(MeshShapes.fan(30_000))))) {
      val mesh = MeshPreparer.prepare(fan, withTangents = true)
      assert(!mesh.hasTangents && mesh.lods == fan.lods)
      MeshAssertions.assertSound(mesh)
    }
  }

  test("triangles in one place count in all versions together") {
    val fan = MeshShapes.fan(8000)
    assert(!CrowdedPlaces.areIn(fan))
    assert(CrowdedPlaces.areIn(MeshShapes.withLods(fan, fan.lods(0), fan.lods(0), fan.lods(0))))
  }

  test("a large flat-shaded mesh and a cone of 5000 sides are not crowded") {
    assert(!CrowdedPlaces.areIn(MeshShapes.flatShaded(MeshShapes.fan(5000))))
    assert(!CrowdedPlaces.areIn(MeshShapes.flatShaded(MeshShapes.terrain(cells = 300, minX = 0, minZ = 0, side = 9, MeshShapes.noisy))))
  }

  private val square = Array(Pga3dPoint(0, 0, 0), Pga3dPoint(0, 0, 1), Pga3dPoint(1, 0, 1), Pga3dPoint(1, 0, 0))

  private val degenerate: Vector[(String, Mesh)] = {
    val place = Pga3dPoint(1, 2, 3)
    val line = Array.tabulate(3)(i => Pga3dPoint(i, 0, 0))
    val uvs = Array(Uv(0, 0), Uv(0, 1), Uv(1, 1), Uv(1, 0))
    val hugeUv = Array(Uv(1e38, -1e38), Uv(-1e38, 1e38), Uv(1e38, 1e38), Uv(Double.NaN, Double.PositiveInfinity))
    Vector(
      "a single triangle" -> Mesh("one", FlatArray.from(square), Array(0, 1, 2), FlatArray.from(uvs)),
      "triangles of no area" -> Mesh("lines", FlatArray.from(square ++ line), Array(0, 1, 2, 4, 5, 6, 0, 2, 3)),
      "nothing but a line" -> Mesh("line", FlatArray.from(line), Array(0, 1, 2, 2, 1, 0)),
      "all vertices in one place" -> Mesh("point", FlatArray.from(Array.fill(300)(place)), Array.range(0, 300)),
      "a million indices of one vertex" -> Mesh("zeros", FlatArray.from(square), new Array[Int](999_999)),
      "uv all zero" -> MeshShapes.sphere(rings = 20),
      "uv out of all measure" -> Mesh("wild uv", FlatArray.from(square), Array(0, 1, 2, 0, 2, 3), FlatArray.from(hugeUv)),
      "duplicate vertices" -> Mesh("twice", FlatArray.from(square ++ square), Array(0, 1, 2, 4, 6, 7), FlatArray.from(uvs ++ uvs)),
      "duplicate triangles" -> Mesh("again", FlatArray.from(square), Array(0, 1, 2, 0, 1, 2, 2, 1, 0, 0, 2, 3), FlatArray.from(uvs)),
      "a vertex not used" -> Mesh("loose", FlatArray.from(square :+ place), Array(0, 1, 2, 0, 2, 3), FlatArray.from(uvs :+ Uv(5, 5))),
      "three triangles on one edge" -> Mesh("fins", FlatArray.from(square ++ line), Array(0, 1, 2, 0, 1, 3, 0, 1, 6)),
      "a size of a micrometre" -> scaled(MeshShapes.sphere(rings = 10), 1e-6),
      "a size below the smallest float" -> scaled(MeshShapes.sphere(rings = 10), 1e-44),
      "a size of 1000 km" -> scaled(MeshShapes.sphere(rings = 10), 1e6),
    )
  }

  for ((name, mesh) <- degenerate; withTangents <- Vector(true, false)) {
    test(s"$name, ${if (withTangents) "with" else "without"} tangents: every number is one") {
      val prepared = MeshPreparer.prepare(mesh, withTangents, seams = Set(square(0)))
      MeshAssertions.assertSound(prepared)
      for (lod <- prepared.lods.indices) {
        assert(MeshAssertions.areaOf(prepared, lod) >= 0.85 * MeshAssertions.areaOf(mesh, lod = 0))
      }
    }
  }

  private def scaled(mesh: Mesh, scale: Double): Mesh = {
    val points = mesh.positions
    for (i <- 0 until points.size) {
      points.set(i, scale * points.x(i), scale * points.y(i), scale * points.z(i))
    }
    new Mesh(mesh.name, points, mesh.surface, mesh.hasTangents, mesh.colors, mesh.indices, mesh.lods)
  }

  /** whatever corner a triangle begins with */
  private def triangles(mesh: Mesh, lod: Int): Set[Set[Pga3dPoint]] =
    mesh.triangles(lod).toArray.map(_.vertices.toSet).toSet

  /** edges with a triangle on one side only */
  private def bordersAlong(mesh: Mesh, lod: Int, places: Set[Pga3dPoint]): Set[Set[Pga3dPoint]] =
    mesh.triangles(lod).toArray.iterator
      .flatMap(_.edges)
      .map(edge => Set(edge.a, edge.b))
      .filter(_.subsetOf(places))
      .toVector
      .groupBy(identity)
      .collect { case (edge, sides) if sides.size == 1 => edge }
      .toSet
}

package me.kright.prostor.importer

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{ColorStream, IndexStream, Mesh, MeshLod, Uv}

import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_INT
import scala.collection.immutable.ArraySeq
import scala.util.Random

object MeshShapes {
  /** `cells`² × 2 triangles, fronts up, uv along x and z, normals of the surface */
  def terrain(cells: Int, minX: Double, minZ: Double, side: Double, height: (Double, Double) => Double)(using Arena): Mesh = {
    val row = cells + 1
    val points = FlatArray.from(Iterator.tabulate(row * row) { i =>
      val x = minX + side * (i % row) / cells
      val z = minZ + side * (i / row) / cells
      Pga3dPoint(x, height(x, z), z)
    })
    val step = 1e-4
    val normals = FlatArray.from(points.toArray.iterator.map { p =>
      Pga3dVector(height(p.x - step, p.z) - height(p.x + step, p.z), 2 * step, height(p.x, p.z - step) - height(p.x, p.z + step))
    })
    val uvs = FlatArray.from(points.toArray.iterator.map(p => Uv(p.x, p.z)))
    val triangles = Array.tabulate(cells * cells) { cell =>
      val corner = cell / cells * row + cell % cells
      Array(corner, corner + row, corner + row + 1, corner, corner + row + 1, corner + 1)
    }.flatten
    Mesh("terrain", points, triangles, uvs, normals)
  }

  /** hills with steps of 5 cm between neighbour vertices, the same on every run */
  def noisy(x: Double, z: Double): Double = {
    val noise = Math.sin(12.9898 * Math.round(x * 100) + 78.233 * Math.round(z * 100)) * 43758.5453
    Math.sin(x) + 0.5 * Math.cos(1.7 * z) + 0.05 * (noise - Math.floor(noise))
  }

  /** of radius 1; closed, so its poles and its first meridian repeat no vertex */
  def sphere(rings: Int)(using Arena): Mesh = {
    val columns = 2 * rings
    val between = for (ring <- 1 until rings; column <- 0 until columns) yield {
      val fromPole = Math.PI * ring / rings
      val around = 2 * Math.PI * column / columns
      Pga3dPoint(Math.sin(fromPole) * Math.cos(around), Math.cos(fromPole), Math.sin(fromPole) * Math.sin(around))
    }
    val points = (between :+ Pga3dPoint(0, 1, 0) :+ Pga3dPoint(0, -1, 0)).toArray
    val top = points.length - 2
    val triangles = Array.newBuilder[Int]
    for (column <- 0 until columns) {
      val next = (column + 1) % columns
      triangles ++= Array(top, next, column)
      for (ring <- 0 until rings - 2) {
        val start = ring * columns
        triangles ++= Array(start + column, start + next, start + columns + column)
        triangles ++= Array(start + next, start + columns + next, start + columns + column)
      }
      triangles ++= Array((rings - 2) * columns + column, (rings - 2) * columns + next, top + 1)
    }
    Mesh("sphere", FlatArray.from(points), triangles.result(), normals = FlatArray.from(points.map(_ - Pga3dPoint(0, 0, 0))))
  }

  /** every triangle with three vertices of its own and its own normal */
  def flatShaded(mesh: Mesh)(using Arena): Mesh = {
    val triangles = mesh.triangles(lod = 0).toArray
    val normals = triangles.flatMap(t => Array.fill(3)(Pga3dVector.crossRightHanded(t.ab, t.ac)))
    val uvs = Array.tabulate(normals.length)(i => Uv(mesh.surface.u(mesh.indices(i)), mesh.surface.v(mesh.indices(i))))
    Mesh("flat " + mesh.name, FlatArray.from(triangles.flatMap(_.vertices)), Array.range(0, normals.length), FlatArray.from(uvs),
      FlatArray.from(normals))
  }

  /** a square post along y without ends: `cells` along it, narrow bevels between the faces, and normals that turn over the bevels alone */
  def beveledPost(width: Double, length: Double, bevel: Double, cells: Int)(using Arena): Mesh = {
    val outer = width / 2
    val inner = outer - bevel
    val around = Vector((outer, -inner), (outer, inner), (inner, outer), (-inner, outer), (-outer, inner), (-outer, -inner), (-inner, -outer),
      (inner, -outer))
    val normals = Vector(Pga3dVector.x, Pga3dVector.z, -Pga3dVector.x, -Pga3dVector.z).flatMap(Vector.fill(2)(_))
    val rings = Array.range(0, cells + 1)
    val points = rings.flatMap(ring => around.map((x, z) => Pga3dPoint(x, length * ring / cells, z)))
    val triangles = for (ring <- rings.init; side <- 0 until 8; corner <- {
      val a = 8 * ring + side
      val b = 8 * ring + (side + 1) % 8
      Vector(a, a + 8, b + 8, a, b + 8, b)
    }) yield corner
    Mesh("post", FlatArray.from(points), triangles, normals = FlatArray.from(rings.flatMap(_ => normals)))
  }

  /** with versions of its own: ranges of its indices and their errors */
  def withLods(mesh: Mesh, lods: MeshLod*): Mesh =
    new Mesh(mesh.name, mesh.positions, mesh.surface, mesh.hasTangents, mesh.colors, mesh.indices, ArraySeq.from(lods))

  /** squares of 5 cm that touch nothing, in a cube of 4 m */
  def leaves(count: Int)(using Arena): Mesh = {
    val random = Random(1)
    def direction(): Pga3dVector = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm

    val points = Array.fill(count) {
      val corner = Pga3dPoint(4 * random.nextDouble(), 4 * random.nextDouble(), 4 * random.nextDouble())
      val along = direction()
      val across = Pga3dVector.crossRightHanded(along, direction()).normalizedByNorm
      Array(corner, corner + along * 0.05, corner + (along + across) * 0.05, corner + across * 0.05)
    }.flatten
    val uvs = Array.fill(count)(Array(Uv(0, 0), Uv(1, 0), Uv(1, 1), Uv(0, 1))).flatten
    val triangles = Array.tabulate(count)(leaf => Array(0, 1, 2, 0, 2, 3).map(4 * leaf + _)).flatten
    Mesh("leaves", FlatArray.from(points), triangles, FlatArray.from(uvs))
  }

  /** squares about an ellipsoid of 5 × 6 × 5 m, more of them outside, lit as it is */
  def crown(count: Int, side: Double)(using Arena): Mesh = {
    val random = Random(2)
    def direction(): Pga3dVector = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm

    val outwards = Array.fill(count)(direction())
    val points = outwards.flatMap { outward =>
      val center = Pga3dPoint(2.5 * outward.x, 3 * outward.y, 2.5 * outward.z).toVectorUnsafe * Math.sqrt(random.between(0.4, 1.0))
      val along = direction() * (side / 2)
      val across = Pga3dVector.crossRightHanded(along, direction()).normalizedByNorm * (side / 2)
      Array(center - along - across, center + along - across, center + along + across, center - along + across).map(_.toPointUnsafe)
    }
    val uvs = Array.fill(count)(Array(Uv(0, 0), Uv(1, 0), Uv(1, 1), Uv(0, 1))).flatten
    Mesh("crown", FlatArray.from(points), Array.tabulate(count)(leaf => Array(0, 1, 2, 0, 2, 3).map(4 * leaf + _)).flatten, FlatArray.from(uvs),
      FlatArray.from(outwards.flatMap(Array.fill(4)(_))))
  }

  /** blades of 3 triangles, 15 to 35 cm high, on a square of 2 m, lit as the ground is */
  def lawn(blades: Int)(using Arena): Mesh = {
    val random = Random(3)
    val points = Array.fill(blades) {
      val foot = Pga3dPoint(2 * random.nextDouble(), 0, 2 * random.nextDouble())
      val turn = 2 * Math.PI * random.nextDouble()
      val aside = Pga3dVector(Math.cos(turn), 0, Math.sin(turn)) * 0.006
      val tip = Pga3dVector(0.05 * random.nextGaussian(), random.between(0.15, 0.35), 0.05 * random.nextGaussian())
      val middle = foot + Pga3dVector(0.4 * tip.x, 0.5 * tip.y, 0.4 * tip.z)
      Array(foot - aside, foot + aside, middle - aside * 0.8, middle + aside * 0.8, foot + tip)
    }.flatten
    Mesh("lawn", FlatArray.from(points), Array.tabulate(blades)(blade => Array(0, 1, 2, 2, 1, 3, 2, 3, 4).map(5 * blade + _)).flatten,
      normals = FlatArray.from(Array.fill(points.length)(Pga3dVector.y)))
  }

  /** a flat ring in x and y that looks along -z, or a disc about its middle for `inner` 0 */
  def ring(inner: Double, outer: Double, corners: Int, z: Double = 0)(using Arena): Mesh = {
    val first = if (inner > 0) corners else 1

    def around(radius: Double): Vector[Pga3dPoint] =
      Vector.tabulate(corners)(i => Pga3dPoint(radius * Math.cos(2 * Math.PI * i / corners), radius * Math.sin(2 * Math.PI * i / corners), z))

    val points = (if (inner > 0) around(inner) else Vector(Pga3dPoint(0, 0, z))) ++ around(outer)
    val triangles = Array.tabulate(corners) { i =>
      val (a, b) = (first + i, first + (i + 1) % corners)
      if (inner > 0) Array(i, b, a, i, (i + 1) % corners, b) else Array(0, b, a)
    }.flatten
    Mesh("ring", FlatArray.from(points), triangles, normals = FlatArray.from(points.map(_ => Pga3dVector(0, 0, -1))))
  }

  /** Cards of grass or bushes, each two squares crosswise, 4 triangles.
   *
   * @param over   metres of the side of the ground
   * @param across those of the other side, 0 for a square */
  def tufts(count: Int, side: Double, over: Double, across: Double = 0)(using Arena): Mesh = {
    val random = Random(6)
    val points = Array.fill(count) {
      val foot = Pga3dPoint(over * random.nextDouble(), 0, (if (across > 0) across else over) * random.nextDouble())
      val turn = Math.PI * random.nextDouble()
      Array(turn, turn + Math.PI / 2).flatMap { angle =>
        val aside = Pga3dVector(Math.cos(angle), 0, Math.sin(angle)) * (side / 2)
        val up = Pga3dVector(0, side * random.between(0.8, 1.2), 0)
        Array(foot - aside, foot + aside, foot + aside + up, foot - aside + up)
      }
    }.flatten
    val squares = points.length / 4
    Mesh("tufts", FlatArray.from(points), Array.tabulate(squares)(square => Array(0, 1, 2, 0, 2, 3).map(4 * square + _)).flatten,
      FlatArray.from(Array.fill(squares)(Array(Uv(0, 0), Uv(1, 0), Uv(1, 1), Uv(0, 1))).flatten), FlatArray.from(Array.fill(points.length)(Pga3dVector.y)))
  }

  def joined(a: Mesh, b: Mesh)(using Arena): Mesh = {
    val meshes = Vector(a, b)
    def gathered[T](f: (Mesh, Int) => T): Iterator[T] =
      meshes.iterator.flatMap(mesh => Iterator.tabulate(mesh.positions.size)(f(mesh, _)))

    Mesh("joined",
      FlatArray.from(gathered(_.positions(_))),
      triangles = Array.tabulate(a.indices.size)(a.indices(_)) ++ Array.tabulate(b.indices.size)(b.indices(_) + a.positions.size),
      uvs = FlatArray.from(gathered((mesh, vertex) => Uv(mesh.surface.u(vertex), mesh.surface.v(vertex)))),
      normals = FlatArray.from(gathered((mesh, vertex) => mesh.surface.normal(vertex))))
  }

  /** the vertices of a mesh, its only version made of other triangles */
  def withTriangles(mesh: Mesh, triangles: Array[Int])(using Arena): Mesh = {
    val indices = IndexStream.allocate(triangles.length, mesh.positions.size)
    for (i <- triangles.indices) {
      indices(i) = triangles(i)
    }
    new Mesh(mesh.name, mesh.positions, mesh.surface, mesh.hasTangents, mesh.colors, indices, ArraySeq(MeshLod(0, triangles.length, 0.0)))
  }

  /** `count` triangles round one vertex */
  def fan(count: Int)(using Arena): Mesh = {
    val rim = Array.tabulate(count)(i => Pga3dPoint(Math.cos(2 * Math.PI * i / count), 0, Math.sin(2 * Math.PI * i / count)))
    val triangles = Array.tabulate(count)(i => Array(count, (i + 1) % count, i)).flatten
    Mesh("fan", FlatArray.from(rim :+ Pga3dPoint(0, 0, 0)), triangles, normals = FlatArray.from(Array.fill(count + 1)(Pga3dVector.y)))
  }

  /** each vertex with a colour of its own, so no two are equal */
  def manyColored(mesh: Mesh)(using Arena): Mesh = {
    val colors = ColorStream.allocate(mesh.positions.size)
    for (vertex <- 0 until colors.size) colors.memory.setAtIndex(JAVA_INT, vertex, vertex)
    new Mesh(mesh.name, mesh.positions, mesh.surface, mesh.hasTangents, colors, mesh.indices, mesh.lods)
  }
}

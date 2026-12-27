package me.kright.prostor.model

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** Shapes made by numbers: walls, wheels, posts, windows, what stands for a model that is not drawn yet. uv are metres along each side. */
object SolidMesh {
  /** sides go around the vertical, the top of a texture is up */
  def box(name: String, box: Pga3dAABB)(using Arena): Mesh = {
    def level(y: Double): ArraySeq[Pga3dPoint] = ArraySeq(
      Pga3dPoint(box.min.x, y, box.max.z),
      Pga3dPoint(box.max.x, y, box.max.z),
      Pga3dPoint(box.max.x, y, box.min.z),
      Pga3dPoint(box.min.x, y, box.min.z))

    between(name, from = level(box.min.y), to = level(box.max.y))
  }

  /** the same from the corner of the least numbers to the opposite one */
  def box(name: String, x: Double, y: Double, z: Double, toX: Double, toY: Double, toZ: Double)(using Arena): Mesh =
    box(name, Pga3dAABB(Pga3dPoint(x, y, z), Pga3dPoint(toX, toY, toZ)))

  /** around the axis x, half of it on each side of zero: a wheel */
  def cylinder(name: String, radius: Double, length: Double, sides: Int = 32)(using Arena): Mesh = {
    def circle(x: Double): ArraySeq[Pga3dPoint] = ArraySeq.tabulate(sides) { i =>
      val angle = 2 * Math.PI * i / sides
      Pga3dPoint(x, radius * Math.cos(angle), radius * Math.sin(angle))
    }

    between(name, circle(-length / 2), circle(length / 2), isSmooth = true)
  }

  /** Around the vertical from `y` up to `toY`, `radius` below and `toRadius` at its top: a post, a trunk, a shade of a lamp; 0 is a point. */
  def cone(name: String, radius: Double, toRadius: Double, y: Double, toY: Double, sides: Int = 32)(using Arena): Mesh = {
    require(radius >= 0 && toRadius >= 0 && radius + toRadius > 0 && toY > y, s"mesh '$name' is a cone of $radius to $toRadius m from $y up to $toY m")

    def ring(radius: Double, y: Double): ArraySeq[Pga3dPoint] = ArraySeq.tabulate(sides) { i =>
      val angle = 2 * Math.PI * i / sides
      Pga3dPoint(radius * Math.sin(angle), y, radius * Math.cos(angle))
    }

    between(name, ring(radius, y), ring(toRadius, toY), isSmooth = true)
  }

  /** around zero
   *
   * @param rings from pole to pole, with twice as many sides around */
  def sphere(name: String, radius: Double, rings: Int = 16)(using Arena): Mesh = {
    require(radius > 0 && rings > 1, s"mesh '$name' is a sphere of $radius m and $rings rings")
    ellipsoid(name, Pga3dVector(radius, radius, radius), Pga3dPoint(0, 0, 0), rings)
  }

  /** uv are metres from the upper pole down and along the widest ring
   *
   * @param radii along x, y and z */
  private[model] def ellipsoid(name: String, radii: Pga3dVector, center: Pga3dPoint, rings: Int)(using Arena): Mesh = {
    val step = Math.PI / rings
    val columns = 2 * rings + 1

    // from corner to corner, by the length of the way in the middle between them
    val alongRing = Array.tabulate(2 * rings) { i =>
      val around = (i + 0.5) * step
      step * Math.hypot(radii.x * Math.cos(around), radii.z * Math.sin(around))
    }.scanLeft(0.0)(_ + _)
    val downwards = Array.tabulate(columns) { i =>
      val aside = Math.hypot(radii.x * Math.sin(i * step), radii.z * Math.cos(i * step))
      Array.tabulate(rings) { k =>
        val down = (k + 0.5) * step
        step * Math.hypot(aside * Math.cos(down), radii.y * Math.sin(down))
      }.scanLeft(0.0)(_ + _)
    }

    val triangles = Array.tabulate(2 * rings * rings) { cell =>
      val (row, corner) = (cell / (2 * rings), cell / (2 * rings) * columns + cell % (2 * rings))
      val upper = Array(corner, corner + columns + 1, corner + 1)
      val lower = Array(corner, corner + columns, corner + columns + 1)
      if (row == 0) lower else if (row == rings - 1) upper else lower ++ upper
    }.flatten
    val units = Array.tabulate(columns * (rings + 1)) { i =>
      val (around, down) = (Math.PI * (i % columns) / rings, Math.PI * (i / columns) / rings)
      Pga3dVector(Math.sin(down) * Math.sin(around), Math.cos(down), Math.sin(down) * Math.cos(around))
    }
    Mesh(name, FlatArray.from(units.map(unit => center + Pga3dVector(unit.x * radii.x, unit.y * radii.y, unit.z * radii.z))), triangles,
      uvs = FlatArray.from(Array.tabulate(units.length)(i => Uv(alongRing(i % columns), downwards(i % columns)(i / columns)))),
      normals = FlatArray.from(units.map(unit => Pga3dVector(unit.x / radii.x, unit.y / radii.y, unit.z / radii.z).normalizedByNorm)))
  }

  /** What flat convex faces enclose, each seen from where its corners go counter-clockwise. uv of each are metres from its first corner, u along its first edge. */
  def faces(name: String, outlines: ArraySeq[ArraySeq[Pga3dPoint]])(using Arena): Mesh = {
    for (outline <- outlines) require(outline.size > 2, s"mesh '$name' has a face of ${outline.size} corners")
    val normals = outlines.map(facing)
    val firsts = outlines.scanLeft(0)(_ + _.size)
    Mesh(name, FlatArray.from(outlines.flatten),
      triangles = outlines.indices.flatMap(face => fan(outlines(face).size).flatMap(_.map(firsts(face) + _))).toArray,
      uvs = FlatArray.from(outlines.indices.flatMap(face => inMetres(outlines(face), normals(face)))),
      normals = FlatArray.from(outlines.indices.flatMap(face => outlines(face).map(_ => normals(face)))))
  }

  /** Flat and seen from its front alone: a window, a sign, a mirror. A `Material.doubleSided` shows its back too.
   *
   * @param corners of a convex outline, counter-clockwise for who looks at the front; the first two are its lower edge */
  def pane(name: String, corners: Pga3dPoint*)(using Arena): Mesh = {
    require(corners.size > 2, s"mesh '$name' is a pane of ${corners.size} corners")
    val outline = corners.to(ArraySeq)
    val normal = facing(outline)
    Mesh(name, FlatArray.from(outline), fan(outline.size).flatten,
      uvs = FlatArray.from(inMetres(outline, normal)),
      normals = FlatArray.from(outline.map(_ => normal)))
  }

  /** What is seen from the side, as wide everywhere: the body of a car, a roof, a wedge.
   *
   * @param outline convex, z and y of its corners, along the bottom to the front and back over the top */
  def alongX(name: String, halfWidth: Double)(outline: (Double, Double)*)(using Arena): Mesh = {
    def side(x: Double): ArraySeq[Pga3dPoint] = outline.reverseIterator.map((z, y) => Pga3dPoint(x, y, z)).to(ArraySeq)

    between(name, side(-halfWidth), side(halfWidth))
  }

  /** a square rod of any direction: a pillar, a railing */
  def bar(name: String, from: Pga3dPoint, to: Pga3dPoint, thickness: Double)(using Arena): Mesh = {
    val way = (to - from).normalizedByNorm
    val across = Pga3dVector.crossRightHanded(if (Math.abs(way.y) < 0.99) Pga3dVector(0, 1, 0) else Pga3dVector(0, 0, 1), way).normalizedByNorm * (thickness / 2)
    val up = Pga3dVector.crossRightHanded(way, across)

    def square(at: Pga3dPoint): ArraySeq[Pga3dPoint] = ArraySeq(at - across - up, at + across - up, at + across + up, at - across + up)

    between(name, square(from), square(to))
  }

  /** What two flat convex outlines of as many points span; the points go counter-clockwise for who looks at `to` from outside. One of the two may be a single point.
   *
   * @param isSmooth the light goes over from side to side, as on a cylinder */
  def between(name: String, from: ArraySeq[Pga3dPoint], to: ArraySeq[Pga3dPoint], isSmooth: Boolean = false)(using Arena): Mesh = {
    val count = from.size
    require(count > 2 && to.size == count, s"mesh '$name' is between outlines of $count and ${to.size} points")

    require(!isPoint(from) || !isPoint(to), s"mesh '$name' is between two points")

    val normals = ArraySeq.tabulate(count) { i =>
      Pga3dVector.crossRightHanded(from((i + 1) % count) - to(i), to((i + 1) % count) - from(i)).normalizedByNorm
    }
    // a point has no end to be seen
    val (startOf, endOf) = (if (isPoint(from)) 0 else count, if (isPoint(to)) 0 else count)
    val vertices = 4 * count + startOf + endOf
    val positions = FlatArray[Pga3dPoint](vertices)
    val ofVertices = FlatArray[Pga3dVector](vertices)
    val uvs = FlatArray[Uv](vertices)

    def put(vertex: Int, place: Pga3dPoint, normal: Pga3dVector, uv: Uv): Unit = {
      positions(vertex) = place
      ofVertices(vertex) = normal
      uvs(vertex) = uv
    }

    def putEnd(first: Int, outline: ArraySeq[Pga3dPoint], outwards: Pga3dVector): Unit = {
      val flat = inMetres(outline, outwards)
      for (i <- FastRange(count)) put(first + i, outline(i), outwards, flat(i))
    }

    var passed = 0.0
    for (i <- FastRange(count)) {
      val next = (i + 1) % count
      val length = (from(next) - from(i)).norm
      val height = (to(i) - from(i)).norm
      val here = if (isSmooth) normals(i) + normals((i + count - 1) % count) else normals(i)
      val there = if (isSmooth) normals(i) + normals(next) else normals(i)
      put(4 * i, from(i), here, Uv(passed, height))
      put(4 * i + 1, from(next), there, Uv(passed + length, height))
      put(4 * i + 2, to(next), there, Uv(passed + length, 0))
      put(4 * i + 3, to(i), here, Uv(passed, 0))
      passed += length
    }
    if (startOf > 0) putEnd(4 * count, from, if (endOf > 0) -facing(to) else -facing(from))
    if (endOf > 0) putEnd(4 * count + startOf, to, facing(to))

    val ofSide = if (startOf == 0) Array(0, 2, 3) else if (endOf == 0) Array(0, 1, 2) else Array(0, 1, 2, 0, 2, 3)
    val sides = Array.tabulate(count)(i => ofSide.map(4 * i + _)).flatten
    val ofFrom = if (startOf > 0) fan(count).flatMap(corners => Array(corners(0), corners(2), corners(1)).map(4 * count + _)) else Array.empty[Int]
    val ofTo = if (endOf > 0) fan(count).flatMap(_.map(4 * count + startOf + _)) else Array.empty[Int]
    Mesh(name, positions, sides ++ ofFrom ++ ofTo, uvs, ofVertices)
  }

  /** A smooth skin over closed outlines of as many points, one after another, convex ends closed flat: a hull, a wing, a bottle. The first point of each lies beside that of
   * the next. **A point given twice in all of them is a sharp edge along, an outline given twice one around.** All of an outline may be one point: a nose.
   *
   * uv are metres: u around the longest of the outlines, v from the first one on.
   *
   * @param isRing the last goes over into the first: a tyre, a torus */
  def loft(name: String, outlines: ArraySeq[ArraySeq[Pga3dPoint]], isRing: Boolean = false)(using Arena): Mesh = {
    val sides = if (outlines.isEmpty) 0 else outlines(0).size
    require(outlines.size > (if (isRing) 2 else 1) && sides > 2 && outlines.forall(_.size == sides),
      s"mesh '$name' is a skin over outlines of ${outlines.map(_.size).mkString(", ")} points")
    new LoftBuilder(name, outlines, isRing).mesh
  }

  private[model] def isPoint(outline: ArraySeq[Pga3dPoint]): Boolean = outline.forall(_ == outline(0))

  /** towards who sees it go counter-clockwise, by the first triangle that has an area: corners may lie in one line */
  private def facing(outline: ArraySeq[Pga3dPoint]): Pga3dVector = {
    val across = fan(outline.size).map(t => Pga3dVector.crossRightHanded(outline(t(1)) - outline(t(0)), outline(t(2)) - outline(t(0))))
    val least = 1e-9 * across.map(_.norm).max
    across.find(it => !(it.norm < least)).get.normalizedByNorm
  }

  private[model] def fan(corners: Int): Array[Array[Int]] = Array.tabulate(corners - 2)(i => Array(0, i + 1, i + 2))

  /** from the first corner, u along the first edge */
  private[model] def inMetres(outline: ArraySeq[Pga3dPoint], outwards: Pga3dVector): ArraySeq[Uv] = {
    val right = (outline(1) - outline(0)).normalizedByNorm
    val down = Pga3dVector.crossRightHanded(right, outwards)
    outline.map { corner =>
      val way = corner - outline(0)
      Uv(way.antiDotI(right), way.antiDotI(down))
    }
  }
}

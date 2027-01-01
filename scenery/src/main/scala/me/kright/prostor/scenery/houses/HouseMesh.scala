package me.kright.prostor.scenery.houses

import me.kright.gametools.flatarray.{FlatArray, FlatBuffer}
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*
import me.kright.prostor.region.{GroundPoint, HouseFace}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Faces of many houses put together to one mesh, counted from a place on the ground at the level of the sea. */
final class HouseMesh(middle: GroundPoint) {
  private val points = FlatBuffer[Pga3dPoint](4096)
  private val normals = FlatBuffer[Pga3dVector](4096)
  /** of the whole face, where [[normals]] are of its corners */
  private val flat = FlatBuffer[Pga3dVector](4096)
  private val uvs = FlatBuffer[Uv](4096)
  private val codes = ArrayBuffer[HouseCode]()
  private val corners = ArrayBuffer[Int]()
  /** whether what is added from now on belongs to a sight: [[HouseCode.isSight]] */
  var isSight: Boolean = false

  def triangleCount: Int = corners.length / 3

  /** @param foot metres over the sea, from which the face is counted
   *  @param uv   by the place of a corner as the face has it */
  def add(face: HouseFace, foot: Double, code: HouseCode)(uv: Pga3dPoint => Uv): Unit = {
    val lit = if (isSight) code.copy(isSight = true) else code
    val first = points.size
    val ofCorners = face.normals
    for (i <- FastRange(face.corners.size)) {
      val corner = face.corners(i)
      points += Pga3dPoint(corner.x - middle.x, corner.y + foot, corner.z - middle.z)
      normals += (if (ofCorners == null) face.normal else ofCorners(i))
      flat += face.normal
      uvs += uv(corner)
      codes += lit
    }
    for (corner <- face.triangles) corners += first + corner
  }

  /** flat and convex, counterclockwise, y over the sea; uv in metres to the right and up */
  def face(code: HouseCode, corners: Pga3dPoint*): Unit = face(code, FlatArray.from(corners), (u, v) => Uv(u, v))

  def face(code: HouseCode, of: FlatArray[Pga3dPoint], uv: (Double, Double) => Uv): Unit = {
    var sum = Pga3dVector(0, 0, 0)
    for (i <- 1 until of.size - 1) sum = sum + Pga3dVector.crossRightHanded(of(i) - of(0), of(i + 1) - of(0))
    if (sum.norm < 1e-6) return
    val normal = sum.normalizedByNorm
    val axes = new FaceAxes(normal)
    val lit = if (isSight) code.copy(isSight = true) else code
    val first = points.size
    for (i <- FastRange(of.size)) {
      points += Pga3dPoint(of(i).x - middle.x, of(i).y, of(i).z - middle.z)
      normals += normal
      flat += normal
      uvs += uv(axes.along(of(i) - of(0)), axes.up(of(i) - of(0)))
      codes += lit
    }
    for (i <- 1 until of.size - 1) corners ++= ArraySeq(first, first + i, first + i + 1)
  }

  /** An upright box without its bottom, turned so that `along` is one of its sides.
   *
   * @param at the middle of its bottom, y over the sea */
  def box(sides: HouseCode, top: HouseCode, at: Pga3dPoint, along: GroundPoint, length: Double, width: Double, height: Double): Unit = {
    val (a, b) = (along * (0.5 * length), along.right * (0.5 * width))
    val ring = ArraySeq(a * -1 + b, a + b, a - b, a * -1 - b).map(off => Pga3dPoint(at.x + off.x, at.y, at.z + off.z))
    val up = Pga3dVector(0, height, 0)
    for (i <- 0 until 4) face(sides, ring(i), ring((i + 1) % 4), ring((i + 1) % 4) + up, ring(i) + up)
    face(top, ring.map(_ + up)*)
  }

  /** as [[box]], but without the side that touches the wall, the one to the left of `along` */
  def boxBeforeWall(sides: HouseCode, top: HouseCode, at: Pga3dPoint, along: GroundPoint, length: Double, width: Double, height: Double, hasFloor: Boolean): Unit = {
    val (a, b) = (along * (0.5 * length), along.right * (0.5 * width))
    val ring = ArraySeq(a * -1 - b, a * -1 + b, a + b, a - b).map(off => Pga3dPoint(at.x + off.x, at.y, at.z + off.z))
    val up = Pga3dVector(0, height, 0)
    for (i <- 0 until 3) face(sides, ring(i), ring(i + 1), ring(i + 1) + up, ring(i) + up)
    face(top, ring.map(_ + up)*)
    if (hasFloor) face(top, ring.reverse*)
  }

  /** A long low thing along a line: its sides and its top follow the ends.
   *
   * @param from the ground at one end, y over the sea
   * @param low  metres over that where it begins */
  def bar(sides: HouseCode, top: HouseCode, from: Pga3dPoint, to: Pga3dPoint, width: Double, low: Double, high: Double, hasEnds: Boolean = true): Unit = {
    val way = GroundPoint(to.x - from.x, to.z - from.z)
    if (way.length < 0.01) return
    val off = way.right * (0.5 * width / way.length)
    def at(point: Pga3dPoint, side: Double, y: Double): Pga3dPoint = Pga3dPoint(point.x + off.x * side, point.y + y, point.z + off.z * side)

    face(sides, at(from, 1, low), at(to, 1, low), at(to, 1, high), at(from, 1, high))
    face(sides, at(to, -1, low), at(from, -1, low), at(from, -1, high), at(to, -1, high))
    face(top, at(from, 1, high), at(to, 1, high), at(to, -1, high), at(from, -1, high))
    if (hasEnds) {
      face(sides, at(from, -1, low), at(from, 1, low), at(from, 1, high), at(from, -1, high))
      face(sides, at(to, 1, low), at(to, -1, low), at(to, -1, high), at(to, 1, high))
    }
  }

  def isEmpty: Boolean = corners.isEmpty

  def mesh(name: String)(using Arena): Mesh =
    mesh(name, Array.range(0, points.size), corners.toArray, normals(_))((i, vertex, surface, colors) => codes(i).write(vertex, surface, colors))

  /** The same for a node that is turned about y: walls and roofs apart, for each tells its code in a way of its own. */
  def turnable(name: String)(using Arena): Model = {
    val parts = for (frame <- ArraySeq(HouseCodeFrame.Wall, HouseCodeFrame.Roof); own = corners.filter(codes(_).isWall == (frame == HouseCodeFrame.Wall)).toArray if own.nonEmpty) yield {
      val vertices = own.distinct.sorted
      val numbers = Array.fill(points.size)(-1)
      for (i <- FastRange(vertices.length)) numbers(vertices(i)) = i
      // a wall that is bent for the eye would tell another code at each of its pixels
      val normalOf = if (frame == HouseCodeFrame.Wall) flat(_) else normals(_)
      MeshPart(mesh(s"$name ${frame.toString.toLowerCase}", vertices, own.map(numbers(_)), normalOf)((i, vertex, surface, colors) => codes(i).writeTurnable(vertex, flat(i), surface, colors)), HouseMaterial.material(frame))
    }
    Model(new Node(name, parts = parts))
  }

  private def mesh(name: String, vertices: Array[Int], triangles: Array[Int], normalOf: Int => Pga3dVector)(write: (Int, Int, SurfaceStream, ColorStream) => Unit)(using Arena): Mesh = {
    val positions = PositionStream.allocate(vertices.length)
    val surface = SurfaceStream.allocate(vertices.length)
    val colors = ColorStream.allocate(vertices.length)
    for (vertex <- FastRange(vertices.length)) {
      val i = vertices(vertex)
      positions(vertex) = points(i)
      surface.setNormal(vertex, normalOf(i))
      surface.setUv(vertex, uvs(i).u, uvs(i).v)
      write(i, vertex, surface, colors)
    }
    val indices = IndexStream.allocate(triangles.length, vertices.length)
    for (i <- FastRange(triangles.length)) indices(i) = triangles(i)
    new Mesh(name, positions, surface, hasTangents = true, colors, indices, ArraySeq(MeshLod(0, triangles.length, error = 0.0)))
  }
}

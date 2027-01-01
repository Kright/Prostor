package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{LinearColor, Material, Model, Node}
import me.kright.prostor.region.surface.Sheet

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Walls and a roof over any outline as flat faces that enclose a room. Below it is open, unless it hangs in the air.
 *
 * @param shape the outline that was built, by whose points the edges of the faces are numbered
 * @param roof  as it was asked for, or a flat one for what could not be made */
final class HouseBody(val shape: GroundShape, val roof: HouseRoof, val faces: ArraySeq[HouseFace]) {
  /** In two materials, at the places that its faces have; uv are metres along a wall and up it, on a roof along the eaves and up the slope.
   *
   * @param roof lies on the roof alone, all else is `walls` */
  def model(walls: Material, roof: Material)(using Arena): Model = {
    val (ofWalls, ofRoof) = (new Sheet(0, 0), new Sheet(0, 0))
    for (face <- faces) {
      val sheet = if (face.side == HouseSide.Roof) ofRoof else ofWalls
      val normal = face.normal
      val along = if (Math.hypot(normal.x, normal.z) < 1e-3) Pga3dVector(1, 0, 0) else Pga3dVector(normal.z, 0, -normal.x).normalizedByNorm
      val up = Pga3dVector.crossRightHanded(normal, along)
      val ofCorners = face.normals
      val numbers = ArraySeq.tabulate(face.corners.size) { i =>
        val corner = face.corners(i)
        val from = Pga3dVector(corner.x, corner.y, corner.z)
        sheet.vertex(corner.x, corner.y, corner.z, if (ofCorners == null) normal else ofCorners(i), from.antiDotI(along), from.antiDotI(up), LinearColor.white)
      }
      for (i <- face.triangles.indices by 3) sheet.triangle(numbers(face.triangles(i)), numbers(face.triangles(i + 1)), numbers(face.triangles(i + 2)))
    }
    Model(new Node("house", parts = ofWalls.parts("walls", walls) ++ ofRoof.parts("roof", roof)))
  }
}


object HouseBody {
  /** Of a house as it is told, counted from its foot: x and z too, so [[Region.stand]] or any other placement brings it to the ground.
   *
   * @param below metres that its walls go down under the foot, into a slope */
  def of(house: Building, below: Double): HouseBody = {
    val hangs = house.minHeight > 0.6
    of(house.shape.from(house.foot), HouseRoof(house.roof, house.roofHeight, house.roofFall, overhang = 0.35), bottom = if (hangs) house.minHeight else -below, eaves = house.eaves, hasFloor = hangs)
  }

  /** half a metre into the ground */
  def of(house: Building): HouseBody = of(house, below = 0.5)

  /** @param bottom   metres over the foot of the house where its walls begin
   *  @param eaves    where they end and the roof begins
   *  @param isShared whether a neighbour stands at an edge: no eaves stand out there, and a gabled roof has a gable
   *  @param hasFloor whether it is seen from below */
  def of(shape: GroundShape, roof: HouseRoof, bottom: Double, eaves: Double, isShared: Int => Boolean = _ => false, hasFloor: Boolean = false): HouseBody =
    new HouseBuilder(shape, roof, bottom, eaves, isShared, hasFloor).body
}


private final class HouseBuilder(shape: GroundShape, roof: HouseRoof, bottom: Double, eaves: Double, isShared: Int => Boolean, hasFloor: Boolean) {
  private val points = shape.corners
  private val nextOf = shape.nextCorners
  private val previousOf: Array[Int] = {
    val result = new Array[Int](nextOf.length)
    for (i <- nextOf.indices) result(nextOf(i)) = i
    result
  }
  private val faces = ArraySeq.newBuilder[HouseFace]

  val body: HouseBody = {
    val isBuilt = points.length <= 160 && roof.rise > 0.05 && (roof.shape match {
      case RoofShape.Flat => false
      case RoofShape.Skillion => tilted()
      case RoofShape.Sawtooth => sawtooth()
      case RoofShape.Hipped => overEdges(HouseBuilder.straight, _ => false)
      case RoofShape.Mansard => overEdges(HouseBuilder.mansard, _ => false)
      case RoofShape.Gabled => overEdges(HouseBuilder.straight, gables)
      case RoofShape.Gambrel => overEdges(HouseBuilder.mansard, gables)
      case RoofShape.Round => overEdges(HouseBuilder.barrel, gables)
      case RoofShape.HalfHipped => halfHipped()
      case RoofShape.Pyramidal => aroundMiddle(HouseBuilder.cone) || overEdges(HouseBuilder.straight, _ => false)
      case RoofShape.Dome => aroundMiddle(HouseBuilder.dome) || overEdges(HouseBuilder.barrel, _ => false)
      case RoofShape.Onion => aroundMiddle(HouseBuilder.onion) || overEdges(HouseBuilder.barrel, _ => false)
    })
    if (!isBuilt) flat()
    if (hasFloor) {
      val triangles = level(shape)
      for (i <- triangles.indices by 3) {
        val swapped = triangles(i + 1)
        triangles(i + 1) = triangles(i + 2)
        triangles(i + 2) = swapped
      }
      faces += new HouseFace(HouseSide.Floor, -1, at(points, _ => bottom), triangles)
    }
    new HouseBody(shape, if (isBuilt || roof.shape == RoofShape.Flat) roof else HouseRoof(RoofShape.Flat, 0, roof.fall, parapet = roof.parapet), faces.result())
  }

  private def add(face: HouseFace | Null): Unit = if (face != null) faces += face

  private def at(ground: ArraySeq[GroundPoint], y: GroundPoint => Double): FlatArray[Pga3dPoint] = FlatArray.from(ground.map(point => point.at(y(point))))

  /** of a level face; its corners are those of all rings */
  private def level(of: GroundShape): Array[Int] = {
    def ofOutline: Array[Int] = FaceTriangles.of(FlatArray.tabulate[Pga3dPoint](of.outline.size)(of.outline(_).at(0)))

    if (of.holes.isEmpty && of.outline.size <= 40) ofOutline else {
      try FaceTriangles.ofLevel(of)
      catch { case _: RuntimeException => ofOutline }
    }
  }

  private def walls(top: GroundPoint => Double): Unit =
    for (i <- points.indices) {
      val (a, b) = (points(i), points(nextOf(i)))
      add(HouseFace.of(HouseSide.Wall, i, a.at(bottom), b.at(bottom), b.at(Math.max(top(b), bottom)), a.at(Math.max(top(a), bottom))))
    }

  private def flat(): Unit = {
    val inner = if (roof.parapet > 0) HouseOutline.moved(shape, _ => -0.3) else null
    if (inner == null) {
      walls(_ => eaves + roof.parapet)
      faces += new HouseFace(HouseSide.Roof, -1, at(points, _ => eaves + roof.parapet), level(shape))
      return
    }
    val top = eaves + roof.parapet
    walls(_ => top)
    val within = inner.corners
    for (i <- points.indices) {
      val next = nextOf(i)
      add(HouseFace.of(HouseSide.Coping, i, points(i).at(top), points(next).at(top), within(next).at(top), within(i).at(top)))
      add(HouseFace.of(HouseSide.Parapet, i, within(i).at(top), within(next).at(top), within(next).at(eaves), within(i).at(eaves)))
    }
    faces += new HouseFace(HouseSide.Roof, -1, at(within, _ => eaves), level(inner))
  }

  private def tilted(): Boolean = {
    val along = points.map(point => point.x * roof.fall.x + point.z * roof.fall.z)
    val (least, most) = (along.min, along.max)
    def top(point: GroundPoint): Double = eaves + roof.rise * (most - (point.x * roof.fall.x + point.z * roof.fall.z)) / Math.max(most - least, 0.01)
    walls(top)
    faces += new HouseFace(HouseSide.Roof, -1, at(points, top), level(shape))
    true
  }

  /** a row of tilted roofs, each a body on the walls */
  private def sawtooth(): Boolean = {
    val along = points.map(point => point.x * roof.fall.x + point.z * roof.fall.z)
    val across = points.map(point => point.x * roof.fall.right.x + point.z * roof.fall.right.z)
    val (least, most) = (along.min, along.max)
    val teeth = Math.clamp(Math.round((most - least) / 7).toInt, 1, 40)
    val wide = (most - least) / teeth
    walls(_ => eaves)
    for (tooth <- 0 until teeth) {
      def corner(along: Double, across: Double): GroundPoint = roof.fall * along + roof.fall.right * across

      val (from, to) = (least + tooth * wide, least + (tooth + 1) * wide)
      val strip = new GroundShape(FlatArray(corner(from, across.min - 1), corner(to, across.min - 1), corner(to, across.max + 1), corner(from, across.max + 1)).reversedIfClockwise)
      for (piece <- GroundShape.of(shape.toJts.intersection(strip.toJts).nn)) {
        def top(point: GroundPoint): Double = eaves + roof.rise * Math.clamp((to - (point.x * roof.fall.x + point.z * roof.fall.z)) / wide, 0.0, 1.0)

        for (ring <- piece.rings; i <- 0 until ring.size) {
          val (a, b) = (ring(i), ring((i + 1) % ring.size))
          add(HouseFace.of(HouseSide.Gable, -1, a.at(eaves), b.at(eaves), b.at(top(b)), a.at(top(a))))
        }
        faces += new HouseFace(HouseSide.Roof, -1, at(piece.corners, top), level(piece))
      }
    }
    true
  }

  /** the ends of a house and of its wings */
  private lazy val gables: Int => Boolean = {
    val ways = points.indices.map(i => points(nextOf(i)) - points(i))
    def cos(i: Int, k: Int): Double = (ways(i).x * ways(k).x + ways(i).z * ways(k).z) / (ways(i).length * ways(k).length)
    def isConvex(i: Int): Boolean = {
      val (before, after) = (ways(previousOf(i)), ways(i))
      before.z * after.x - before.x * after.z > 0
    }

    val result = {
      if (points.length == 4) points.indices.map(i => Math.abs(ways(i).x * roof.fall.x + ways(i).z * roof.fall.z) > 0.707 * ways(i).length)
      else points.indices.map { i =>
        val (before, after) = (previousOf(i), nextOf(i))
        val isEnd = isConvex(i) && isConvex(after) && cos(before, after) < -0.6 && Math.abs(cos(before, i)) < 0.6
        isEnd && (isShared(i) || ways(i).length < 0.95 * Math.min(ways(before).length, ways(after).length) && ways(i).length < 25)
      }
    }
    i => result(i) && !(points.length > 4 && result(previousOf(i)))
  }

  /** a roof whose height follows the distance from the eaves */
  private def overEdges(profile: RoofProfile, isGable: Int => Boolean): Boolean = {
    val eavesOutline = withOverhang(i => isGable(i))
    val outlines = eavesOutline.rings
    val whole = StraightSkeleton.faces(outlines, ArraySeq(SkeletonStage.gabled(isGable)))
    if (whole == null) return false
    val farthest = whole.map(_.ways.max).max
    val faces = if (profile.steps.length == 1) whole else StraightSkeleton.faces(outlines, profile.steps.map((share, _) => SkeletonStage.gabled(isGable, until = if (share == 1) Double.PositiveInfinity else share * farthest)))
    if (faces == null) return false
    addSkeleton(eavesOutline, faces, isGable, way => profile.height(way / farthest) * roof.rise)
    true
  }

  private def halfHipped(): Boolean = {
    val eavesOutline = withOverhang(i => gables(i))
    val outlines = eavesOutline.rings
    val whole = StraightSkeleton.faces(outlines, ArraySeq(SkeletonStage.gabled(gables)))
    if (whole == null) return false
    val farthest = whole.map(_.ways.max).max
    val faces = StraightSkeleton.faces(outlines, ArraySeq(SkeletonStage.gabled(gables, until = 0.6 * farthest), SkeletonStage.whole))
    if (faces == null) return false
    // the hip over a gable is a slope
    addSkeleton(eavesOutline, faces, gables, _ / farthest * roof.rise)
    true
  }

  private def withOverhang(isGable: Int => Boolean): GroundShape = {
    val moved = if (roof.overhang > 0) HouseOutline.moved(shape, i => if (isGable(i) || isShared(i)) 0 else roof.overhang) else null
    if (moved == null) shape else moved
  }

  private def addSkeleton(outline: GroundShape, skeleton: ArraySeq[SkeletonFace], isGable: Int => Boolean, height: Double => Double): Unit = {
    walls(_ => eaves)
    addEaves(outline)
    for (face <- skeleton) {
      val corners = FlatArray.from(ArraySeq.tabulate(face.corners.size)(i => face.corners(i).at(eaves + height(face.ways(i)))))
      // but for the millimetres of the skeleton it lies on its edge
      val isUpright = isGable(face.edge) && face.area < 0.01 * (face.corners(1) - face.corners(0)).length
      add(HouseFace.of(if (isUpright) HouseSide.Gable else HouseSide.Roof, face.edge, corners))
    }
  }

  private def addEaves(outer: GroundShape): Unit = if (outer ne shape) {
    val out = outer.corners
    for (i <- points.indices) add(HouseFace.of(HouseSide.Eaves, i, points(i).at(eaves), points(nextOf(i)).at(eaves), out(nextOf(i)).at(eaves), out(i).at(eaves)))
  }

  /** all edges go to one point over the middle, by rings that are smaller and higher; false if the middle does not see all of the outline */
  private def aroundMiddle(profile: RoofProfile): Boolean = {
    if (shape.holes.nonEmpty) return false
    val middle = shape.middle
    // how far the middle is within each edge
    val within = points.indices.map { i =>
      val way = points(nextOf(i)) - points(i)
      val off = middle - points(i)
      -(way.right.x * off.x + way.right.z * off.z) / Math.max(way.length, 1e-9)
    }
    if (within.min < 0.05 * Math.sqrt(shape.area)) return false
    val isRound = profile.steps.length > 1
    if (isRound && points.length < 8) {
      // a round thing on an angular house
      val radius = within.min * 0.96
      walls(_ => eaves)
      faces += new HouseFace(HouseSide.Roof, -1, at(points, _ => eaves), level(shape))
      ringed(ArraySeq.tabulate(16)(i => middle + GroundPoint(Math.sin(i * Math.PI / 8), Math.cos(i * Math.PI / 8)) * radius), middle, profile)
    } else {
      val outline = withOverhang(_ => false)
      walls(_ => eaves)
      addEaves(outline)
      ringed(ArraySeq.tabulate(outline.outline.size)(outline.outline(_)), middle, profile)
    }
    true
  }

  private def ringed(outline: ArraySeq[GroundPoint], middle: GroundPoint, profile: RoofProfile): Unit = {
    val n = outline.length
    val radius = outline.map(point => (point - middle).length).sum / n
    val outwards = outline.indices.map { i =>
      val (before, after) = ((outline(i) - outline((i + n - 1) % n)).right, (outline((i + 1) % n) - outline(i)).right)
      (before * (1 / Math.max(before.length, 1e-9)), after * (1 / Math.max(after.length, 1e-9)))
    }
    // between edges that turn by less than 40 degrees a roof is round
    def outwardsAt(i: Int, ofAfter: Boolean): GroundPoint = {
      val (before, after) = outwards(i)
      if (before.x * after.x + before.z * after.z < 0.76) (if (ofAfter) after else before) else {
        val mean = before + after
        mean * (1 / mean.length)
      }
    }
    val rings = (1.0, 0.0) +: profile.rings
    // out and up, of each piece of the profile
    val slopes = rings.zip(rings.tail).map { case ((r, h), (toR, toH)) =>
      val (out, up) = ((toH - h) * roof.rise, (r - toR) * radius)
      val length = Math.max(Math.hypot(out, up), 1e-9)
      (out / length, up / length)
    }
    for (k <- slopes.indices) {
      val ((r, h), (toR, toH)) = (rings(k), rings(k + 1))
      def slopeAt(ring: Int): (Double, Double) = {
        val (a, b) = (slopes(Math.max(ring - 1, 0)), slopes(Math.min(ring, slopes.length - 1)))
        if (a._1 * b._1 + a._2 * b._2 < 0.6) slopes(k) else ((a._1 + b._1) / 2, (a._2 + b._2) / 2)
      }
      for (i <- outline.indices) {
        val next = (i + 1) % n
        def corner(of: Int, r: Double, h: Double): Pga3dPoint = (middle + (outline(of) - middle) * r).at(eaves + h * roof.rise)
        def normal(of: Int, ring: Int): Pga3dVector = {
          val (out, up) = slopeAt(ring)
          val flat = outwardsAt(of, ofAfter = of == i)
          Pga3dVector(flat.x * out, up, flat.z * out).normalizedByNorm
        }
        val isTip = toR < 1e-3
        val corners = if (isTip) FlatArray(corner(i, r, h), corner(next, r, h), corner(i, 0, toH)) else FlatArray(corner(i, r, h), corner(next, r, h), corner(next, toR, toH), corner(i, toR, toH))
        val normals = {
          if (isTip) {
            val (a, b) = (normal(i, k), normal(next, k))
            FlatArray(a, b, (a + b).normalizedByNorm)
          } else FlatArray(normal(i, k), normal(next, k), normal(next, k + 1), normal(i, k + 1))
        }
        val triangles = if (isTip) Array(0, 1, 2) else Array(0, 1, 2, 0, 2, 3)
        faces += new HouseFace(HouseSide.Roof, i, corners, triangles, normals)
      }
    }
  }

  extension (ring: FlatArray[GroundPoint]) private def reversedIfClockwise: FlatArray[GroundPoint] =
    if (GroundShape.signedArea(ring) > 0) ring else FlatArray.from(ArraySeq.tabulate(ring.size)(i => ring(ring.size - 1 - i)))
}


/** How a roof rises from the eaves to its middle.
 *
 * @param steps the share of the way inwards and that of the rise there, the last is 1 and 1; between them it is straight. Of an onion the shares of the way go back first */
private final class RoofProfile(val steps: ArraySeq[(Double, Double)]) {
  def height(share: Double): Double = {
    val (to, high) = steps.find((to, _) => share <= to).getOrElse(steps.last)
    val (from, low) = steps.takeWhile((before, _) => before < to).lastOption.getOrElse((0.0, 0.0))
    low + (high - low) * Math.min((share - from) / (to - from), 1)
  }

  /** the share of the radius that is left, and that of the rise */
  def rings: ArraySeq[(Double, Double)] = steps.map((share, rise) => (1 - share, rise))
}


private object HouseBuilder {
  val straight: RoofProfile = new RoofProfile(ArraySeq((1, 1)))
  val cone: RoofProfile = straight
  val mansard: RoofProfile = new RoofProfile(ArraySeq((0.3, 0.68), (1, 1)))
  val barrel: RoofProfile = new RoofProfile(ArraySeq(20, 42, 66, 90).map(degrees => (1 - Math.cos(Math.toRadians(degrees)), Math.sin(Math.toRadians(degrees)))))
  val dome: RoofProfile = new RoofProfile(ArraySeq(18, 36, 54, 72, 90).map(degrees => (1 - Math.cos(Math.toRadians(degrees)), Math.sin(Math.toRadians(degrees)))))
  val onion: RoofProfile = new RoofProfile(ArraySeq((-0.09, 0.10), (-0.06, 0.22), (0.12, 0.35), (0.42, 0.47), (0.72, 0.60), (0.88, 0.74), (0.96, 0.88), (1, 1)))
}

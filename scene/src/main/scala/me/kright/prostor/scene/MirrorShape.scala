package me.kright.prostor.scene

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{Mesh, Placement}

/** The glass of a mirror as its reflection needs it: the least rectangle around it, and how it is bent. The width of the rectangle is that side which is
 * nearer to the horizontal of the mesh, whose y is up.
 *
 * @param rectangle its normal is that of the middle of the glass and points to who looks into the mirror; the whole glass is behind its plane or in it
 * @param depth     metres from that plane to the deepest of the glass
 * @param bendRight what the normal of the middle has to be given for that of the right end, `halfRight / radius` of a ball; 0 of a flat glass
 * @param bendUp    the same for the top
 * @param aim       in the space of the rectangle, null for one that looks where its mesh does */
final case class MirrorShape(rectangle: Pga3dRectangle, depth: Double, bendRight: Pga3dVector, bendUp: Pga3dVector, aim: MirrorAim | Null = null) derives CanEqual {
  /** the rectangle as it would stand if the glass itself were turned about its middle: what is reflected is reflected by this one */
  val reflecting: Pga3dRectangle =
    if (aim == null) rectangle else rectangle.copy(halfRight = aim.turn.sandwich(rectangle.halfRight), halfUp = aim.turn.sandwich(rectangle.halfUp))

  /** Metres before the plane of [[reflecting]] where its picture begins: before all of the glass, a half of which is before that plane, and the rim around it. */
  val begins: Double = if (aim == null) MirrorAim.least else {
    val normal = reflecting.normalizedNormal
    Math.abs(rectangle.halfRight.antiDotI(normal)) + Math.abs(rectangle.halfUp.antiDotI(normal)) + aim.clearance
  }

  def isFlat: Boolean = bendRight == Pga3dVector.zero && bendUp == Pga3dVector.zero

  /** 1 / the radius along the width, 1/m, above 0 for a convex one */
  def curvatureAcross: Double = bendRight.antiDotI(rectangle.halfRight) / rectangle.halfRight.antiDotI(rectangle.halfRight)

  /** along the height */
  def curvatureUp: Double = bendUp.antiDotI(rectangle.halfUp) / rectangle.halfUp.antiDotI(rectangle.halfUp)

  /** in the direction where it is the least; below 0 the glass is hollow */
  def leastCurvature: Double = {
    val twist = 0.5 * (bendRight.antiDotI(rectangle.halfUp) + bendUp.antiDotI(rectangle.halfRight)) / (rectangle.halfRight.norm * rectangle.halfUp.norm)
    0.5 * (curvatureAcross + curvatureUp) - Math.hypot(0.5 * (curvatureAcross - curvatureUp), twist)
  }

  /** whether it reflects anything to `eye`; an aimed one is as deep as [[begins]] */
  def isSeenFrom(eye: Pga3dPoint): Boolean =
    (eye v rectangle.plane) > 0 && (aim == null || (eye - reflecting.center).antiDotI(reflecting.normalizedNormal) > begins)

  /** where the light has been `metres` before it met the glass that `eye` sees at (x, y) of the rectangle */
  def seenAt(eye: Pga3dPoint, x: Double, y: Double, metres: Double): Pga3dPoint = {
    val at = rectangle.pointAt(x, y)
    val ray = (at - eye).normalizedByNorm
    if (aim == null) at + reflected(ray, x, y) * metres
    else {
      val normal = reflecting.normalizedNormal
      val on = at - ray * ((at - rectangle.center).antiDotI(normal) / ray.antiDotI(normal))
      val from = on - rectangle.center
      on + reflected(ray, from.antiDotI(reflecting.halfRight) / reflecting.halfRight.normSquare, from.antiDotI(reflecting.halfUp) / reflecting.halfUp.normSquare) * metres
    }
  }

  /** @param ray unit, to (x, y) of [[reflecting]] */
  private def reflected(ray: Pga3dVector, x: Double, y: Double): Pga3dVector = {
    val normal = (reflecting.normalizedNormal + aimed(bendRight) * x + aimed(bendUp) * y).normalizedByNorm
    ray - normal * (2 * ray.antiDotI(normal))
  }

  /** what is said of the mesh, turned as [[reflecting]] is */
  def aimed(bend: Pga3dVector): Pga3dVector = if (aim == null) bend else aim.turn.sandwich(bend)

  /** @param aim in the world */
  def at(place: Placement, aim: MirrorAim | Null = null): MirrorShape = {
    val pose = place.pose
    MirrorShape(Pga3dRectangle(
      center = place(rectangle.center),
      halfRight = pose.sandwich(rectangle.halfRight) * place.scale,
      halfUp = pose.sandwich(rectangle.halfUp) * place.scale), depth * place.scale, pose.sandwich(bendRight), pose.sandwich(bendUp), aim)
  }
}


object MirrorShape {
  given CanEqual[MirrorShape | Null, Null] = CanEqual.derived

  /** 1/m, less than this is what rounding makes of a flat mesh */
  private[scene] inline val leastBend = 1e-3
  /** to each side */
  private inline val turns = 22

  /** Of the finest version, bent as its normals fan out. */
  def of(mesh: Mesh): MirrorShape = {
    val lod = mesh.lods(0)
    var twiceArea = Pga3dVector.zero
    var middle = Pga3dVector.zero
    var meanNormal = Pga3dVector.zero
    FastRange.cfor(lod.firstIndex, _ < lod.firstIndex + lod.indexCount, _ + 1) { i =>
      middle += mesh.positions(mesh.indices(i)).toVectorUnsafe / lod.indexCount
      meanNormal += mesh.surface.normal(mesh.indices(i)) / lod.indexCount
      if ((i - lod.firstIndex) % 3 == 0) {
        val a = mesh.positions(mesh.indices(i))
        twiceArea += Pga3dVector.crossRightHanded(mesh.positions(mesh.indices(i + 1)) - a, mesh.positions(mesh.indices(i + 2)) - a)
      }
    }
    require(twiceArea.norm > 0, s"${mesh.name} is to be a mirror and has no front: its triangles look to all sides alike")

    val byTriangles = leastAround(mesh, twiceArea.normalizedByNorm)
    val (ofRight, ofUp) = bendOf(mesh, byTriangles, middle.toPointUnsafe, meanNormal)
    if (ofRight.norm < leastBend && ofUp.norm < leastBend) return flat(mesh, byTriangles)

    // the middle of the rectangle is not that of the triangles
    val from = byTriangles.center - middle.toPointUnsafe
    val normal = meanNormal + ofRight * from.antiDotI(byTriangles.halfRight.normalizedByNorm) + ofUp * from.antiDotI(byTriangles.halfUp.normalizedByNorm)
    val around = leastAround(mesh, normal.normalizedByNorm)
    val (alongRight, alongUp) = bendOf(mesh, around, middle.toPointUnsafe, meanNormal)
    flat(mesh, around).copy(bendRight = alongRight * around.halfRight.norm, bendUp = alongUp * around.halfUp.norm)
  }

  private def flat(mesh: Mesh, rectangle: Pga3dRectangle): MirrorShape = {
    val lod = mesh.lods(0)
    val normal = rectangle.normalizedNormal
    var depth = 0.0
    FastRange.cfor(lod.firstIndex, _ < lod.firstIndex + lod.indexCount, _ + 1) { i =>
      depth = Math.max(depth, (rectangle.center - mesh.positions(mesh.indices(i))).antiDotI(normal))
    }
    MirrorShape(rectangle, depth, Pga3dVector.zero, Pga3dVector.zero)
  }

  /** the least by area of those turned by up to an eighth of a turn from the horizontal, of equal ones the one turned least */
  private def leastAround(mesh: Mesh, normal: Pga3dVector): Pga3dRectangle = {
    val someUp = if (Math.abs(normal.y) < 0.9) Pga3dVector(0, 1, 0) else Pga3dVector(0, 0, 1)
    val right = Pga3dVector.crossRightHanded(someUp, normal).normalizedByNorm
    val up = Pga3dVector.crossRightHanded(normal, right)

    var best = around(mesh, normal, right, up)
    for (turn <- 1 to turns; side <- FastRange(2)) {
      val angle = Math.PI / 4 * turn / turns * (1 - 2 * side)
      val found = around(mesh, normal, right * Math.cos(angle) + up * Math.sin(angle), up * Math.cos(angle) - right * Math.sin(angle))
      if (found.normal.norm < best.normal.norm * (1 - 1e-6)) best = found
    }
    best
  }

  private def around(mesh: Mesh, normal: Pga3dVector, right: Pga3dVector, up: Pga3dVector): Pga3dRectangle = {
    val lod = mesh.lods(0)
    var (left, bottom, rightmost, top, front) = (Double.PositiveInfinity, Double.PositiveInfinity, Double.NegativeInfinity, Double.NegativeInfinity, Double.NegativeInfinity)
    FastRange.cfor(lod.firstIndex, _ < lod.firstIndex + lod.indexCount, _ + 1) { i =>
      val at = mesh.positions(mesh.indices(i)).toVectorUnsafe
      left = Math.min(left, at.antiDotI(right))
      rightmost = Math.max(rightmost, at.antiDotI(right))
      bottom = Math.min(bottom, at.antiDotI(up))
      top = Math.max(top, at.antiDotI(up))
      front = Math.max(front, at.antiDotI(normal))
    }
    Pga3dRectangle(
      center = (right * ((left + rightmost) / 2) + up * ((bottom + top) / 2) + normal * front).toPointUnsafe,
      halfRight = right * ((rightmost - left) / 2),
      halfUp = up * ((top - bottom) / 2))
  }

  /** What a normal turns by in a metre to the right and in a metre up, by least squares over all vertices. */
  private def bendOf(mesh: Mesh, rectangle: Pga3dRectangle, middle: Pga3dPoint, meanNormal: Pga3dVector): (ofRight: Pga3dVector, ofUp: Pga3dVector) = {
    val lod = mesh.lods(0)
    val (normal, right, up) = (rectangle.normalizedNormal, rectangle.halfRight.normalizedByNorm, rectangle.halfUp.normalizedByNorm)
    var (xx, xy, yy) = (0.0, 0.0, 0.0)
    var (byX, byY) = (Pga3dVector.zero, Pga3dVector.zero)
    FastRange.cfor(lod.firstIndex, _ < lod.firstIndex + lod.indexCount, _ + 1) { i =>
      val from = mesh.positions(mesh.indices(i)) - middle
      val (x, y) = (from.antiDotI(right), from.antiDotI(up))
      val turned = mesh.surface.normal(mesh.indices(i)) - meanNormal
      val aside = turned - normal * turned.antiDotI(normal)
      xx += x * x
      xy += x * y
      yy += y * y
      byX += aside * x
      byY += aside * y
    }
    val determinant = xx * yy - xy * xy
    (ofRight = (byX * yy - byY * xy) / determinant, ofUp = (byY * xx - byX * xy) / determinant)
  }
}

package me.kright.prostor.view

import me.kright.gametools.pga3d.geom.Pga3dRectangle
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}

import scala.collection.immutable.ArraySeq

/** Displays before a viewer, who looks along +z of a pose with y up, so to the right is -x. The world is seen through them as through
 * windows: where two of them touch, the picture goes on, and what is between two others is hidden, not left out.
 *
 * @param screens from left to right, in metres of the pose, their normals to the viewer
 * @param head    in metres of the pose
 * @param near    of [[Camera]]
 * @param hiddenPixels between two displays of one window, which its driver does not show: `MonitorRig` of `prostor-monitors` */
final case class Displays(screens: ArraySeq[Pga3dRectangle], head: Pga3dPoint = Pga3dPoint(0, 0, 0), near: Double = 0.1, hiddenPixels: Int = 0) derives CanEqual {
  require(screens.nonEmpty, "no displays")

  /** @param areas one for each display, or one that is cut into equal columns */
  def viewpoint(pose: Pga3dMotor, areas: ArraySeq[DisplayArea]): Viewpoint = {
    require(fits(areas.size), s"${screens.size} displays for ${areas.size} windows: it is one window or one for each")

    val parts = partsOf(areas)
    val eye = pose.sandwich(head).toPointUnsafe
    Viewpoint(eye, ArraySeq.tabulate(screens.size) { i =>
      val camera = Camera.through(pose.sandwich(screens(i)), eye).copy(near = near)
      ViewGroup(camera, parts(i).x, parts(i).y, parts(i).width, parts(i).height)
    })
  }

  def fits(windows: Int): Boolean = windows == 1 || windows == screens.size

  /** What is hidden between neighbours, `most` pixels beside each of them at most, so a wide gap has two strips. None where the pictures meet or lie one over
   * the other. A strip ends where its neighbours are seen to, if all stand upright, so no direction is in two. It does not depend on the head. With
   * [[hiddenPixels]] there is none: the picture has a place for what is hidden already.
   *
   * @param areas as for [[viewpoint]] */
  def hidden(areas: ArraySeq[DisplayArea], most: Int): ArraySeq[HiddenStrip] = if (most == 0 || hiddenPixels > 0) ArraySeq.empty else {
    val parts = partsOf(areas)
    ArraySeq.from(0 until screens.size - 1).flatMap(i => hiddenBetween(screens(i), parts(i), screens(i + 1), parts(i + 1), most))
  }

  /** @param areas of windows, in their pixels */
  def partsOf(areas: ArraySeq[DisplayArea]): ArraySeq[DisplayArea] = if (areas.size == screens.size) areas else areas(0).columns(screens.size, hiddenPixels)

  /** the one in the middle, where a player looks: for menus and what else is not to lie over a seam
   *
   * @param areas as for [[viewpoint]]; the place is in their pixels */
  def middleOf(areas: ArraySeq[DisplayArea]): DisplayArea = partsOf(areas)(screens.size / 2)

  private def hiddenBetween(left: Pga3dRectangle, ofLeft: DisplayArea, right: Pga3dRectangle, ofRight: DisplayArea, most: Int): ArraySeq[HiddenStrip] = {
    val up = left.halfUp.normalizedByNorm
    val from = left.pointAt(1, 0)
    val between = right.pointAt(-1, 0) - from
    val rise = between antiDotI up
    val across = between - up * rise
    if ((across antiDotI (left.halfRight + right.halfRight)) <= 0) return ArraySeq.empty

    val gap = across.norm
    val pixel = 2 * Math.max(left.halfRight.norm / ofLeft.width, right.halfRight.norm / ofRight.width)
    val pixelUp = 2 * Math.max(left.halfUp.norm / ofLeft.height, right.halfUp.norm / ofRight.height)
    val bottom = Math.min(-left.halfUp.norm, rise - right.halfUp.norm)
    val top = Math.max(left.halfUp.norm, rise + right.halfUp.norm)

    // as many whole pixels as there is place for; the sum of a gap and a width is not exact
    def strip(start: Double, width: Double): HiddenStrip = HiddenStrip(
      Pga3dRectangle(
        center = from + across * ((start + width / 2) / gap) + up * ((bottom + top) / 2),
        halfRight = across * (width / 2 / gap),
        halfUp = up * ((top - bottom) / 2)),
      width = (width / pixel + 1e-6).toInt,
      height = Math.round((top - bottom) / pixelUp).toInt,
      beside = ofLeft)

    val widest = most * pixel
    if (gap < pixel * (1 - 1e-6)) ArraySeq.empty
    else if (gap <= 2 * widest) ArraySeq(strip(0, gap))
    else ArraySeq(strip(0, widest), strip(gap - widest, widest))
  }
}


object Displays {
  /** straight ahead
   *
   * @param aspect the width over the height */
  def single(fovY: Double, aspect: Double): Displays = {
    val halfHeight = Math.tan(fovY / 2)
    row(count = 1, width = 2 * halfHeight * aspect, height = 2 * halfHeight, distance = 1)
  }

  /** Equal monitors side by side; the middle, of an even number of them the seam there, is straight ahead. While the head stays at zero
   * only ratios matter.
   *
   * @param distance from the head to the middle
   * @param turn     of each to the one before it, towards the viewer
   * @param gap      between the pictures of two neighbours: both borders */
  def row(count: Int, width: Double, height: Double, distance: Double, turn: Double = 0, gap: Double = 0): Displays = {
    val toRight = ArraySeq.tabulate(count) { i =>
      val angle = (i - (count - 1) * 0.5) * turn
      Pga3dVector(-Math.cos(angle), 0, -Math.sin(angle))
    }
    val seams = toRight.scanLeft(Pga3dPoint(0, 0, 0))((seam, right) => seam + right * (width + gap))
    val centers = toRight.indices.map(i => seams(i) + toRight(i) * ((width + gap) / 2))
    val middle = if (count % 2 == 1) centers(count / 2) else seams(count / 2)
    val toPlace = Pga3dPoint(0, 0, distance) - middle
    Displays(ArraySeq.tabulate(count) { i =>
      Pga3dRectangle(centers(i) + toPlace, halfRight = toRight(i) * (width / 2), halfUp = Pga3dVector(0, height / 2, 0))
    })
  }

  /** Displays that touch, by the directions in which their upright edges are seen.
   *
   * @param edges from left to right, one more than displays; radians to the right of straight ahead, less than half a turn between two
   * @param fovY  of the middle display */
  def fan(edges: ArraySeq[Double], fovY: Double): Displays = {
    val angles = edges.zip(edges.drop(1)).map((left, right) => right - left)
    require(angles.nonEmpty && angles.forall(angle => angle > 0 && angle < Math.PI), s"edges of displays from left to right: ${edges.mkString(", ")}")

    val places = edges.map(edge => Pga3dPoint(-Math.sin(edge), 0, Math.cos(edge)))
    val halfUp = Pga3dVector(0, Math.cos(angles(angles.size / 2) / 2) * Math.tan(fovY / 2), 0)
    Displays(ArraySeq.tabulate(angles.size) { i =>
      val halfRight = (places(i + 1) - places(i)) * 0.5
      Pga3dRectangle(places(i) + halfRight, halfRight, halfUp)
    })
  }
}

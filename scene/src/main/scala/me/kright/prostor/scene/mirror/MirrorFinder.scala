package me.kright.prostor.scene.mirror

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.{Pga3dRectangle, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{Camera, ViewGroup}
import me.kright.prostor.scene.{MirrorFade, MirrorShape, MirrorView, given}

import scala.collection.immutable.ArraySeq

/** Finds which part of a glass displays show, and the camera that sees what is reflected there. Its numbers are kept from glass to glass, so it makes the views alone. */
private[scene] final class MirrorFinder {
  /** corners of what a display shows, in halves of the rectangle: -1 to 1 along `halfRight` and `halfUp` */
  private var xs = new Array[Double](MirrorFinder.mostCorners)
  private var ys = new Array[Double](MirrorFinder.mostCorners)
  private var nextXs = new Array[Double](MirrorFinder.mostCorners)
  private var nextYs = new Array[Double](MirrorFinder.mostCorners)
  private var count = 0

  /** around what all displays show, the bezels between them with it, in the same halves */
  private val seen = new LeastWindow
  /** the most pixels that `halfRight` and `halfUp` have anywhere there */
  private var acrossHalf = 0.0
  private var upHalf = 0.0
  /** of the camera behind the glass */
  private val window = new LeastWindow

  /** @param displays    the first that sees the glass is that of the eye
   *  @param scale       pixels of the picture for one of the display
   *  @param longestSide of the picture, pixels
   *  @return null if none of it is seen, or it is so small that `fade` leaves it no picture */
  def find(glass: MirrorShape, displays: ArraySeq[ViewGroup], scale: Double, longestSide: Int, fade: MirrorFade): MirrorView | Null = {
    seen.clear()
    acrossHalf = 0
    upHalf = 0
    var eye: Pga3dPoint | Null = null
    for (i <- FastRange(displays.length)) {
      val camera = displays(i).cameras(0)
      if ((eye == null || eye.nn == camera.eye) && glass.isSeenFrom(camera.eye) && add(glass.rectangle, displays(i))) eye = camera.eye
    }
    val from = eye
    if (from == null) return null

    val width = seen.width * acrossHalf
    val height = seen.height * upHalf
    val longer = Math.max(width, height)
    // of the whole glass, or one that leaves the display would fade
    val share = fade.shareAt(2 * Math.max(acrossHalf, upHalf))
    if (longer < MirrorFinder.leastPixels || share == 0) return null

    val camera = cameraFor(glass, from)
    val taken = Math.min(scale, longestSide / longer)
    // rounded up, but not for the last digits of a whole number
    MirrorView(glass, from, camera, Math.max(Math.ceil(width * taken - 0.01).toInt, 1), Math.max(Math.ceil(height * taken - 0.01).toInt, 1),
      pixels = width * height, share = share)
  }

  private def cameraFor(glass: MirrorShape, eye: Pga3dPoint): Camera = {
    val rectangle = glass.reflecting
    val normal = rectangle.normalizedNormal
    val toEye = eye - rectangle.center
    val distance = toEye.antiDotI(normal)
    val nearer = MirrorFinder.nearer(glass, toEye.norm)
    val image = rectangle.center + (toEye - normal * (2 * distance)) * nearer
    window.clear()
    // along the edges, for of a bent glass it is not a corner whose ray goes the farthest
    val steps = if (glass.isFlat) 1 else 8
    for (i <- FastRange(steps)) {
      val x = seen.width * i / steps
      val y = seen.height * i / steps
      meet(glass, eye, image, seen.left + x, seen.bottom)
      meet(glass, eye, image, seen.right, seen.bottom + y)
      meet(glass, eye, image, seen.right - x, seen.top)
      meet(glass, eye, image, seen.left, seen.top - y)
    }
    Camera(image, forward = normal, up = rectangle.halfUp.normalizedByNorm, Pga3dViewWindow(window.left, window.right, window.bottom, window.top),
      near = distance * nearer + glass.begins, begins = distance * nearer)
  }

  /** the camera is to see what is reflected at (x, y) of the glass */
  private def meet(glass: MirrorShape, eye: Pga3dPoint, image: Pga3dPoint, x: Double, y: Double): Unit = {
    val normal = glass.reflecting.normalizedNormal
    val up = glass.reflecting.halfUp.normalizedByNorm
    val from = glass.seenAt(eye, x, y, MirrorView.reach) - image
    val ahead = from.antiDotI(normal)
    window.add(from.antiDotI(Pga3dVector.crossRightHanded(normal, up)) / ahead, from.antiDotI(up) / ahead)
  }

  /** @return whether the display shows any of it */
  private def add(glass: Pga3dRectangle, display: ViewGroup): Boolean = {
    for (i <- FastRange(4)) {
      xs(i) = if (i == 0 || i == 3) -1 else 1
      ys(i) = if (i < 2) -1 else 1
    }
    count = 4
    val camera = display.cameras(0)
    val sides = camera.window
    val (right, up, ahead) = (camera.axisRight, camera.axisUp, camera.axisForward)
    cut(glass, camera.eye, ahead, atLeast = camera.near)
    cut(glass, camera.eye, right - ahead * sides.left, atLeast = 0)
    cut(glass, camera.eye, ahead * sides.right - right, atLeast = 0)
    cut(glass, camera.eye, up - ahead * sides.bottom, atLeast = 0)
    cut(glass, camera.eye, ahead * sides.top - up, atLeast = 0)

    val perX = display.width / sides.width
    val perY = display.height / sides.height
    for (i <- FastRange(count)) {
      seen.add(xs(i), ys(i))
      val at = glass.pointAt(xs(i), ys(i)) - camera.eye
      val depth = at.antiDotI(ahead)
      val (x, y) = (at.antiDotI(right) / depth, at.antiDotI(up) / depth)
      acrossHalf = Math.max(acrossHalf, MirrorFinder.pixels(glass.halfRight, right - ahead * x, up - ahead * y, perX / depth, perY / depth))
      upHalf = Math.max(upHalf, MirrorFinder.pixels(glass.halfUp, right - ahead * x, up - ahead * y, perX / depth, perY / depth))
    }
    count > 0
  }

  /** leaves what is so far from the eye along `axis`, by Sutherland and Hodgman */
  private def cut(glass: Pga3dRectangle, eye: Pga3dPoint, axis: Pga3dVector, atLeast: Double): Unit = {
    val atCenter = axis.antiDotI(glass.center - eye) - atLeast
    val perX = axis.antiDotI(glass.halfRight)
    val perY = axis.antiDotI(glass.halfUp)
    var kept = 0
    for (i <- FastRange(count)) {
      val j = if (i + 1 == count) 0 else i + 1
      val here = atCenter + perX * xs(i) + perY * ys(i)
      val there = atCenter + perX * xs(j) + perY * ys(j)
      if (here >= 0) {
        nextXs(kept) = xs(i)
        nextYs(kept) = ys(i)
        kept += 1
      }
      if (here >= 0 != there >= 0) {
        val share = here / (here - there)
        nextXs(kept) = xs(i) + share * (xs(j) - xs(i))
        nextYs(kept) = ys(i) + share * (ys(j) - ys(i))
        kept += 1
      }
    }
    count = kept
    val oldXs = xs
    val oldYs = ys
    xs = nextXs
    ys = nextYs
    nextXs = oldXs
    nextYs = oldYs
  }
}


private object MirrorFinder {
  /** How many times nearer to the glass the image of an eye is than the eye. Bent by two radii a glass has two images, one for each side; between them
   * is the place from where the ends of both sides err alike, in pixels of the display. */
  private def nearer(glass: MirrorShape, distance: Double): Double = {
    val (width, height) = (glass.rectangle.halfRight.norm, glass.rectangle.halfUp.norm)
    (width / (1 + 2 * distance * glass.curvatureAcross) + height / (1 + 2 * distance * glass.curvatureUp)) / (width + height)
  }

  /** a glass that is smaller than this on every display shows the sky */
  inline val leastPixels = 4.0
  /** four, and one more for each plane that cuts */
  private inline val mostCorners = 10

  private def pixels(half: Pga3dVector, right: Pga3dVector, up: Pga3dVector, perX: Double, perY: Double): Double =
    Math.hypot(half.antiDotI(right) * perX, half.antiDotI(up) * perY)
}


/** around points that are added one by one */
private final class LeastWindow {
  var left = 0.0
  var right = 0.0
  var bottom = 0.0
  var top = 0.0

  def width: Double = right - left

  def height: Double = top - bottom

  def clear(): Unit = {
    left = Double.PositiveInfinity
    right = Double.NegativeInfinity
    bottom = Double.PositiveInfinity
    top = Double.NegativeInfinity
  }

  def add(x: Double, y: Double): Unit = {
    left = Math.min(left, x)
    right = Math.max(right, x)
    bottom = Math.min(bottom, y)
    top = Math.max(top, y)
  }
}

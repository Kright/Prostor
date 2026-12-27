package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dVector

import scala.collection.immutable.ArraySeq

/** All displays of a viewpoint by the angles they are seen at. An eye looks ahead, the mean way to the middles of the displays, with y up.
 * On its map `x` is the angle to the right and `y` that of Mercator upwards, `asinh(tan(elevation))`: so a circle in the field of view is a
 * circle there, and the scale changes with the elevation alone, by its cosine. */
final class EyeField(val viewpoint: Viewpoint) {
  private val cameras = viewpoint.groupsOfEye.flatMap(_.cameras)
  private val ahead = sumOf(cameras.map(_.towards(0.5, 0.5).normalizedByNorm))
  private val right = Pga3dVector.crossRightHanded(ahead, sumOf(cameras.map(_.up.normalizedByNorm))).normalizedByNorm
  private val up = Pga3dVector.crossRightHanded(right, ahead)

  /** a display for each eye */
  val screens: ArraySeq[EyeScreen] =
    for (group <- viewpoint.groupsOfEye; layer <- group.cameras.indices) yield EyeScreen(group, layer, inEye)

  /** of all displays */
  val pixels: Long = screens.map(screen => screen.width.toLong * screen.height).sum
  /** steradians */
  val largestPixel: Double = screens.map(_.pixelSteradians).max

  /** what the first camera sees ahead, above and beside it, by which [[right]], [[up]] and [[ahead]] go when all turn */
  private val turned = new EyeAxes(viewpoint)

  private val edges = for (screen <- screens; i <- 0 to 4; (x, y) <- ArraySeq((i / 4.0, 0.0), (i / 4.0, 1.0), (0.0, i / 4.0), (1.0, i / 4.0)))
    yield screen.rayAt(x, y)
  private val xs = edges.map(ray => Math.atan2(ray.x, ray.z))
  private val ys = edges.map(ray => EyeField.mercator(ray.y / Math.hypot(ray.x, ray.z)))

  /** of what the displays cover */
  val middleX: Double = (xs.min + xs.max) / 2
  val middleY: Double = (ys.min + ys.max) / 2
  val width: Double = xs.max - xs.min
  val height: Double = ys.max - ys.min

  /** Whether the displays of `other` are seen at the same angles, to a hundredth of the finest pixel there is: then this holds for it too,
   * wherever the viewer went and turned. Allocates nothing. */
  def holdsFor(other: Viewpoint): Boolean = {
    if (viewpoint eq other) return true
    if (viewpoint.groupsOfEye.length != other.groupsOfEye.length) return false

    var i = 0
    while (i < viewpoint.groupsOfEye.length) {
      val (mine, others) = (viewpoint.groupsOfEye(i), other.groupsOfEye(i))
      if (mine.x != others.x || mine.y != others.y || mine.width != others.width || mine.height != others.height || mine.cameras.length != others.cameras.length) return false

      var layer = 0
      while (layer < mine.cameras.length) {
        var number = 0
        while (number < EyeField.numbers) {
          val off = EyeField.number(viewpoint, mine.cameras(layer), number) - EyeField.number(other, others.cameras(layer), number)
          if (Math.abs(off) > 1e-6) return false
          number += 1
        }
        layer += 1
      }
      i += 1
    }
    true
  }

  /** the axes of the map for a viewpoint this [[holdsFor]], unit vectors of the world */
  inline def rightOf(other: Viewpoint): Pga3dVector = turned.of(right, other)

  inline def upOf(other: Viewpoint): Pga3dVector = turned.of(up, other)

  inline def aheadOf(other: Viewpoint): Pga3dVector = turned.of(ahead, other)

  private def inEye(direction: Pga3dVector): Pga3dVector =
    Pga3dVector(direction antiDotI right, direction antiDotI up, direction antiDotI ahead)

  private def sumOf(directions: ArraySeq[Pga3dVector]): Pga3dVector = directions.reduce(_ + _).normalizedByNorm
}


object EyeField {
  given CanEqual[EyeField | Null, Null] = CanEqual.derived

  /** `before` where it holds for this viewpoint, else a new one: for who keeps one from frame to frame */
  def of(viewpoint: Viewpoint, before: EyeField | Null): EyeField = if (before != null && before.holdsFor(viewpoint)) before else new EyeField(viewpoint)

  private inline val numbers = 10

  /** how a camera looks and stands to the first one of its viewpoint: these numbers do not change when all of them move and turn together */
  private def number(viewpoint: Viewpoint, camera: Camera, i: Int): Double = {
    val first = viewpoint.groupsOfEye(0).cameras(0)
    i match {
      case 0 => camera.window.left
      case 1 => camera.window.right
      case 2 => camera.window.bottom
      case 3 => camera.window.top
      case 4 => camera.forward antiDotI first.forward
      case 5 => camera.forward antiDotI first.up
      case 6 => volume(first.forward, first.up, camera.forward)
      case 7 => camera.up antiDotI first.forward
      case 8 => camera.up antiDotI first.up
      case _ => volume(first.forward, first.up, camera.up)
    }
  }

  private def volume(a: Pga3dVector, b: Pga3dVector, c: Pga3dVector): Double = Pga3dVector.crossRightHanded(a, b) antiDotI c

  /** asinh, cut 5° before the poles, where it is infinite */
  private def mercator(tangent: Double): Double = {
    val least = Math.min(Math.abs(tangent), 11.4)
    Math.copySign(Math.log(least + Math.sqrt(least * least + 1)), tangent)
  }
}

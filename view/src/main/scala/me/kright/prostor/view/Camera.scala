package me.kright.prostor.view

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.matrix.Matrix4d
import me.kright.gametools.pga3d.geom.{Pga3dConvexVolume, Pga3dRectangle, Pga3dViewMatrix4d, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}

/**
 * Who looks, in the conventions of [[Pga3dViewMatrix4d]]: the depth is 1 at `near` and falls to 0 at infinity.
 *
 * @param up not parallel to `forward`; neither has to be a unit vector, nor `up` perpendicular to `forward`
 * @param near along the axis of the view, not along the ray
 * @param begins along the axis too: how far from the eye its ways begin, before that is no air of theirs. For the image of an eye behind a mirror that is the glass
 * @param far   along the axis too: nothing is drawn beyond it. All depths are less by `near / far`, so it is 0 there, where floats are the finest: for an eye that stands far away, see [[fromAfar]] */
final case class Camera(eye: Pga3dPoint, forward: Pga3dVector, up: Pga3dVector, window: Pga3dViewWindow, near: Double = 0.1, begins: Double = 0, far: Double = Double.PositiveInfinity) derives CanEqual {
  /** Without perspective, but for what no eye sees: the same way from more than 100 km, so narrow that what is `distance` ahead, along the axis, is as large as it was. A thing of a picture's height
   * nearer or farther than that is drawn half a pixel off at most. The air is still that from the eye on, and what was behind the eye is seen too: all within 1 km and 100 times `distance` of
   * the place looked at. */
  def fromAfar(distance: Double): Camera = {
    require(distance > 0, s"a view from afar at $distance m")
    val whole = Camera.farthest + Camera.timesFarther * distance
    val around = Camera.metresAround + Camera.timesAround * distance
    val times = whole / distance
    copy(eye = eye - axisForward * (whole - distance), near = whole - around, begins = begins + whole - distance, far = whole + around,
      window = Pga3dViewWindow(left = window.left / times, right = window.right / times, bottom = window.bottom / times, top = window.top / times))
  }

  /** the axes of the view, unit vectors at right angles */
  def axisForward: Pga3dVector = forward.normalizedByNorm

  def axisRight: Pga3dVector = Pga3dVector.crossRightHanded(axisForward, up).normalizedByNorm

  def axisUp: Pga3dVector = Pga3dVector.crossRightHanded(axisRight, axisForward)

  /** `near` over the metres along the axis is more than the depth by this; 0 for `far` at infinity */
  private[prostor] def depthOfFar: Double = near / far

  /** From metres counted from `origin` to the clip space: `perspective * view` of [[Pga3dViewMatrix4d]] bit for bit, by one array, but for `far`. */
  def toClip(origin: Pga3dPoint): ArrayView2dFlat[Double] = {
    val clip = Matrix4d(new Array[Double](16))
    ClipMatrix.writePerspective(clip, axisRight, axisUp, axisForward, (eye - origin).toPointUnsafe, window, near, depthOfFar)
    clip
  }

  /** what is seen, in metres counted from `origin`: left, right, bottom, top, near */
  def volume(origin: Pga3dPoint): Pga3dConvexVolume = Pga3dViewMatrix4d.viewVolume(toClip(origin))

  /** Through a point of the picture, (0, 0) at its top left corner and (1, 1) at the bottom right one.
   * One metre long along the axis of the view, so the place seen there is `eye + towards(x, y) * (near / depth)`. */
  def towards(x: Double, y: Double): Pga3dVector = {
    axisRight * MathUtil.interpolate(window.left, window.right, x) + axisUp * MathUtil.interpolate(window.top, window.bottom, y) + axisForward
  }

  /** [[towards]] the other way: where in the picture a point is, or beside it; none for one that is not before the eye */
  def placeOf(point: Pga3dPoint): Option[(x: Double, y: Double)] = {
    val way = point - eye
    val ahead = way.antiDotI(axisForward)
    if (ahead > 0) Some((x = (way.antiDotI(axisRight) / ahead - window.left) / window.width, y = (window.top - way.antiDotI(axisUp) / ahead) / window.height)) else None
  }
}


object Camera {
  // metres of `fromAfar`: a thousandth of an angle is a pixel, and floats hold the depth of all around to 1e-7 of `metresAround`
  private inline val farthest = 1e5
  private inline val timesFarther = 1000.0
  private inline val metresAround = 1000.0
  private inline val timesAround = 100.0

  /** Looks along the z axis of the pose with y up, as a model of glTF faces; so the picture's right is -x of the pose. */
  def apply(pose: Pga3dMotor, fovY: Double, aspect: Double): Camera = {
    Camera(pose.origin, forward = pose.axisZ, up = pose.axisY, Pga3dViewWindow.symmetric(fovY, aspect))
  }

  /** A monitor or a mirror seen by an eye that may be off its axis; the eye is on the side its normal points to. */
  def through(screen: Pga3dRectangle, eye: Pga3dPoint): Camera = {
    require((eye v screen.plane) > 0, s"the eye is not in front of the screen, on the side its normal points to: $eye, $screen")

    Camera(eye, forward = -screen.normal, up = screen.halfUp, Pga3dViewWindow.through(screen, eye))
  }
}

package me.kright.prostor.engine.handle

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{Camera, ViewGroup, Viewpoint}

/** One display of a [[Viewpoint]] as a mouse has it: where places are in the pixels of `FrameInput.x` and `y`, and what way a pixel looks. Used again in each frame.
 * A way is from the eye to a place. */
private[engine] final class HandleView {
  private var display = 0
  private var group: ViewGroup | Null = null
  private var margin = 0
  /** to the right, up, ahead */
  private val axes = FlatArray[Pga3dVector](3)

  private def camera: Camera = group.nn.cameras(0)

  def eye: Pga3dPoint = camera.eye

  def near: Double = camera.near

  def right: Pga3dVector = axes(0)

  def up: Pga3dVector = axes(1)

  def forward: Pga3dVector = axes(2)

  /** of what is shown, in pixels */
  def height: Int = group.nn.height - 2 * margin

  /** metres for a pixel, one metre ahead */
  def pixel: Double = 1 / perY

  /** Through the display that shows a place, or else one that it is beside; false if it is behind all.
   *
   * @param place its first element */
  def lookAt(viewpoint: Viewpoint, place: FlatArray[Pga3dPoint]): Boolean = {
    var beside = -1
    var i = 0
    while (i < viewpoint.groups.length) {
      look(viewpoint, i)
      val way = place(0) - eye
      if (ahead(way) > near) {
        if (shows(viewpoint, x(way), y(way))) return true
        if (beside < 0) beside = i
      }
      i += 1
    }
    if (beside >= 0) look(viewpoint, beside)
    beside >= 0
  }

  /** through the display under the mouse; outside of all it is the last one */
  def lookThrough(viewpoint: Viewpoint, x: Double, y: Double): Unit = {
    val last = Math.min(display, viewpoint.groups.length - 1)
    var i = 0
    while (i < viewpoint.groups.length) {
      look(viewpoint, i)
      if (shows(viewpoint, x, y)) return
      i += 1
    }
    look(viewpoint, last)
  }

  /** as far as a person sees it to be: for a view from afar that is from where the one with perspective is seen */
  def distance(way: Pga3dVector): Double = way.norm - camera.begins

  /** whether a drag may take what is at `way` to so many metres along the axis */
  def reaches(ahead: Double, way: Pga3dVector): Boolean =
    if (camera.far.isInfinite) ahead > 0 && ahead < HandleView.mostTimes * Math.sqrt(HandleView.dot(way, way)) else ahead > camera.near && ahead < camera.far

  /** metres along the axis of the view */
  def ahead(way: Pga3dVector): Double = way.antiDotI(axes(2))

  def x(way: Pga3dVector): Double = group.nn.x - margin + (way.antiDotI(axes(0)) / ahead(way) - camera.window.left) * perX

  def y(way: Pga3dVector): Double = group.nn.y - margin + (camera.window.top - way.antiDotI(axes(1)) / ahead(way)) * perY

  /** pixels to the right for each metre by which the place moves `along` */
  def moveX(way: Pga3dVector, along: Pga3dVector): Double = perX * moved(way, along, axes(0))

  def moveY(way: Pga3dVector, along: Pga3dVector): Double = -perY * moved(way, along, axes(1))

  /** How far along an axis the way goes to what the pixel sees, one metre ahead. A number and not the way: that is an object whenever HotSpot does not inline this. */
  def seenAlong(x: Double, y: Double, axis: Pga3dVector): Double = {
    val right = (x - group.nn.x + margin) / perX + camera.window.left
    val up = camera.window.top - (y - group.nn.y + margin) / perY
    HandleView.dot(axes(0), axis) * right + HandleView.dot(axes(1), axis) * up + HandleView.dot(axes(2), axis)
  }

  private def look(viewpoint: Viewpoint, display: Int): Unit = {
    this.display = display
    margin = viewpoint.margin
    val next = viewpoint.groups(display)
    if (next ne group) {
      group = next
      axes(0) = camera.axisRight
      axes(1) = camera.axisUp
      axes(2) = camera.axisForward
    }
  }

  private def shows(viewpoint: Viewpoint, x: Double, y: Double): Boolean =
    viewpoint.groups(display).contains(Math.floor(x).toInt + margin, Math.floor(y).toInt + margin)

  /** pixels a metre, one metre ahead */
  private def perX: Double = group.nn.width / camera.window.width

  private def perY: Double = group.nn.height / camera.window.height

  private def moved(way: Pga3dVector, along: Pga3dVector, axis: Pga3dVector): Double = {
    val far = ahead(way)
    (along.antiDotI(axis) * far - way.antiDotI(axis) * ahead(along)) / (far * far)
  }
}


private[engine] object HandleView {
  /** the farthest that a drag takes a thing, in ways from the eye to where it was */
  inline val mostTimes = 100.0

  /** `antiDotI` that is no call: HotSpot has no room left for it at the end of a turn of [[PlaceHandles]], and then made objects of both, 80 bytes, in every third run */
  inline def dot(a: Pga3dVector, b: Pga3dVector): Double = a.x * b.x + a.y * b.y + a.z * b.z
}

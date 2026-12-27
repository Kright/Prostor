package me.kright.prostor.editor

import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.engine.camera.{OrbitCamera, OrbitView}
import me.kright.prostor.view.{Camera, Viewpoint}

/** the eye of the editor, an [[OrbitCamera]] */
private[editor] final class EditorCamera(app: ProstorApp) {
  private[editor] val orbit = new OrbitCamera(OrbitView.looking(from = Pga3dPoint(-6, 3, 9), to = Pga3dPoint(0, 1, 0)))
  orbit.fovY = EditorCamera.fovY
  private var seen: Viewpoint | Null = null

  /** as [[look]] has found it for this frame */
  def viewpoint: Viewpoint = seen.nn

  /** once a frame, unless a menu has the keys */
  def follow(): Unit = orbit.follow(app.input, app.dt, app.height)

  /** once a frame, after [[follow]] */
  def look(): Unit = seen = app.look(orbit)

  /** At once before the whole of a box, as near as its corners let: Home and the point of the numpad stay farther, for they show it from each side.
   *
   * @param sight from its middle to the eye, of any length */
  def show(box: Pga3dAABB, sight: Pga3dVector): Unit = {
    val view = OrbitView.looking(from = box.center + sight, to = box.center)
    val camera = Camera(box.center + sight, forward = -sight, up = Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(EditorCamera.fovY, app.width.toDouble / app.height))
    val (tanX, tanY) = (camera.window.right * EditorCamera.shareOfWidth, camera.window.top * EditorCamera.shareOfHeight)
    orbit.view = view.copy(distance = box.vertices.iterator.map { corner =>
      val way = corner - box.center
      Math.max(Math.abs(way.antiDotI(camera.axisRight)) / tanX, Math.abs(way.antiDotI(camera.axisUp)) / tanY) - way.antiDotI(camera.axisForward)
    }.max)
  }

  /** as the point of the numpad does with what is chosen */
  def glideTo(box: Pga3dAABB): Unit = orbit.glideTo(orbit.view.around(box, EditorCamera.fovY))
}


private object EditorCamera {
  private inline val fovY = 0.7
  /** of the picture for what is shown: at the right the panel is over it */
  private inline val shareOfWidth = 0.75
  private inline val shareOfHeight = 0.85
}

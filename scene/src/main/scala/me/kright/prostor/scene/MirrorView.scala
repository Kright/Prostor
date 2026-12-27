package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.Camera

/** What an eye sees in a glass, as a picture that a camera behind the glass takes.
 *
 * @param glass  in the world
 * @param eye    of who looks into it
 * @param camera at the image of the eye, looks out of the glass; what is behind the glass it does not see
 * @param width  pixels of the picture, about as many as the glass has on the displays
 * @param pixels that the glass takes on the displays, where it is finest
 * @param share  of the picture in what the glass shows, above 0; the rest is the sky, see [[MirrorFade]] */
final case class MirrorView(glass: MirrorShape, eye: Pga3dPoint, camera: Camera, width: Int, height: Int, pixels: Double, share: Double) derives CanEqual


object MirrorView {
  given CanEqual[MirrorView | Null, Null] = CanEqual.derived

  /** A bent glass has no single image of the eye, so its rays are right to all things at this distance alone; how much they err nearer and farther:
   * `scene/DESIGN.md`. */
  inline val reach = 8.0
}

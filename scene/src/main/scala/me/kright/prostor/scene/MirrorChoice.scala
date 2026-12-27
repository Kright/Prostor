package me.kright.prostor.scene


/** Which mirrors have a picture taken by a camera where the [[SceneReflections]] of the scene could show the world too: [[SceneMirrors.choice]]. Asked in each
 * frame that has reflections for each glass that a display sees; without them all have one that [[SceneMirrors.fade]] leaves it. */
trait MirrorChoice {
  /** @param pixels      that the glass takes on the displays
   *  @param wasByCamera what this one was the last time */
  def isByCamera(glass: MirrorShape, pixels: Double, wasByCamera: Boolean): Boolean
}


object MirrorsByCamera extends MirrorChoice {
  override def isByCamera(glass: MirrorShape, pixels: Double, wasByCamera: Boolean): Boolean = true
}


object MirrorsByRays extends MirrorChoice {
  override def isByCamera(glass: MirrorShape, pixels: Double, wasByCamera: Boolean): Boolean = false
}


/** What is cheaper: a picture has a price of its own, a ray one for each pixel.
 *
 * @param least pixels of a glass that has a picture, measured on an RTX 4080 with one ray a pixel
 * @param band  a glass that has a picture keeps it down to `least / band`, or one that stands at the edge would go to and fro */
final case class MirrorsByPixels(least: Double = 140_000, band: Double = 1.5) extends MirrorChoice {
  require(least >= 0 && band >= 1, s"mirrors by pixels: the least $least is to be 0 or more, and the band $band 1 or more")

  override def isByCamera(glass: MirrorShape, pixels: Double, wasByCamera: Boolean): Boolean = pixels >= (if (wasByCamera) least / band else least)
}

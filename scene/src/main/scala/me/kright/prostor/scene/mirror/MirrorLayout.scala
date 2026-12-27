package me.kright.prostor.scene.mirror

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.view.{HdrPicture, ViewGroup}
import me.kright.prostor.scene.{MirrorChoice, MirrorFade, MirrorShape, MirrorView, SceneMirrors, given}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Which mirrors have a picture by a camera, and where in one image. It keeps its numbers from frame to frame. */
private[scene] final class MirrorLayout {
  private val finder = new MirrorFinder
  private val rows = new MirrorRows

  /** of the last [[place]], the highest first */
  val views: ArrayBuffer[MirrorView] = ArrayBuffer[MirrorView]()

  /** of the last [[place]]: aimed ones without a picture, and those with radii of their own */
  val aimed: ArrayBuffer[MirrorShape] = ArrayBuffer[MirrorShape]()

  /** of all pictures together */
  def width: Int = rows.width

  def height: Int = rows.height

  /** @param scale       pixels of a picture for one that its glass has on the displays
   *  @param longestSide of a picture, pixels
   *  @param isFrame     whether the next one is to know what was chosen
   *  @return a group for each of [[views]], none if no display sees a glass */
  def place(glasses: ArrayBuffer[PlacedGlass], displays: ArraySeq[ViewGroup], scale: Double, longestSide: Int, fade: MirrorFade, choice: MirrorChoice, isFrame: Boolean,
            picture: HdrPicture): ArraySeq[ViewGroup] = {
    views.clear()
    aimed.clear()
    // two eyes of a headset would need two pictures: not done
    val hasPictures = displays.forall(_.cameras.size == 1)
    for (i <- FastRange(glasses.length)) {
      val glass = glasses(i)
      val view = if (hasPictures) finder.find(glass.shape, displays, scale, longestSide, fade) else null
      if (view == null) addAimed(glass.shape)
      else {
        val isByCamera = choice.isByCamera(glass.shape, view.pixels, glass.isByCamera)
        if (isFrame) glass.isByCamera = isByCamera
        if (isByCamera) views += view else addAimed(glass.shape)
      }
    }
    if (views.isEmpty) return ArraySeq.empty

    views.sortInPlaceBy(view => -view.height)
    while (views.length > SceneMirrors.most) addAimed(views.remove(views.length - 1).glass)
    rows.pack(views, picture)
  }

  private def addAimed(glass: MirrorShape): Unit = if (glass.aim != null && aimed.length < SceneMirrors.most) aimed += glass
}

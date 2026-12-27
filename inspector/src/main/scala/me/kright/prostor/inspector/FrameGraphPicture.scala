package me.kright.prostor.inspector

/** One small picture in the image of [[FrameGraphPictures]]; its place is in pixels.
 *
 * @param turn which of the frames takes it */
private[inspector] final class FrameGraphPicture(val turn: Int, val left: Int, val top: Int, val width: Int, val height: Int) {
  var isPainted = false
  /** why there is nothing to see; null if there is */
  var fault: String | Null = null
}

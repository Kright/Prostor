package me.kright.prostor.bench

import me.kright.prostor.view.HdrPicture

/** Two pictures of one scene that are not the same bit for bit.
 *
 * @param light null if the two are of different shapes
 * @param shown the same */
final class PictureDifference(val before: BenchPicture, val after: BenchPicture) {
  private def isAlike(a: BenchImage, b: BenchImage): Boolean = a.width == b.width && a.height == b.height && a.format == b.format

  val light: ImageDifference | Null = if (isAlike(before.light, after.light)) ImageDifference.ofLight(before.light, after.light, PictureDifference.dark) else null
  val shown: ImageDifference | Null = if (isAlike(before.shown, after.shown)) ImageDifference.ofShown(before.shown, after.shown) else null

  /** by how much and where */
  def text: String = {
    val ofShown = if (shown == null) s"shown: ${after.shown.shape}, before ${before.shown.shape}" else PictureDifference.textOfShown(shown)
    val ofLight = if (light == null) s"light: ${after.light.shape}, before ${before.light.shape}" else PictureDifference.textOfLight(light)
    s"$ofShown\n    $ofLight"
  }
}


object PictureDifference {
  /** a hundredth of the white of the screen, as a texel holds it */
  private val dark: Float = (HdrPicture.white * 0.01).toFloat

  private def textOfShown(of: ImageDifference): String = {
    if (of.isNone) "nothing of it is seen: what is shown is the same"
    else f"shown: ${count(of)}, by ${255 * of.errors(of.worst)}%.0f of 255 at most, by over 8 in ${of.countOver(8.5 / 255)}; ${place(of)}"
  }

  private def textOfLight(of: ImageDifference): String =
    if (of.isNone) "the light is the same" else f"light: ${count(of)}, by ${100 * of.errors(of.worst)}%.2g %% at most; ${place(of)}"

  private def count(of: ImageDifference): String = f"${of.count} of ${of.errors.length} pixels differ (${100.0 * of.count / of.errors.length}%.2g %%)"

  private def place(of: ImageDifference): String = {
    val (left, top, right, bottom) = of.box
    s"most at ${of.worst % of.width}, ${of.worst / of.width}, all in $left..${right - 1}, $top..${bottom - 1}"
  }
}

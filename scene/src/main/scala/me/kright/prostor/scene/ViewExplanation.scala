package me.kright.prostor.scene


/** A part of a node in one view.
 *
 * @param view    a display, a strip or a mirror
 * @param objects of the part that are drawn: it may be repeated
 * @param pixel   of the screen where the centre of the nearest object is; null if it is on no screen */
final case class ViewExplanation(view: String, kind: ViewKind, verdict: ViewVerdict, objects: Int, pixel: ScreenPixel | Null) derives CanEqual {
  override def toString: String = s"$view: $text"

  private[scene] def text: String = {
    val at = if (pixel == null) "its centre is off the screen" else s"its centre is at the pixel $pixel"
    verdict match {
      case ViewVerdict.Seen => s"seen, $at"
      case ViewVerdict.Drawn => if (kind == ViewKind.Mirror) "drawn" else s"drawn, $at"
      case ViewVerdict.Covered => s"all of it is behind other things; $at"
      case ViewVerdict.Pixelless => s"drawn, and leaves no pixel: it faces away, is one hole, is very small or thin, or is just beside the screen; $at"
      case ViewVerdict.OffScreen => "drawn, on no screen: for the glare"
      case ViewVerdict.Beyond(side, metres) => s"not drawn, ${CountText.metres(metres)} ${side.text}"
      case ViewVerdict.Ended(by, end) => s"not drawn: by `lod` of $by it ends at ${CountText.metres(end)}"
      case ViewVerdict.NotBegun(by, begin) =>
        if (begin.isInfinite) s"not drawn: `lod` of $by has no distance for it" else s"not drawn: by `lod` of $by it begins at ${CountText.metres(begin)}"
      case ViewVerdict.NotForKind(by) => s"not drawn: `seenIn` of $by leaves out ${if (kind == ViewKind.Mirror) "mirrors" else "displays"}"
    }
  }
}

package me.kright.prostor.scene

/** How small a mirror has a picture of its own where no rays can show what it reflects: [[SceneMirrors.fade]]. Sizes are pixels of the longer side of the
 * whole glass, on the display that shows it finest.
 *
 * @param gone  as large and smaller it has none, takes no time and reflects the sky as any metal
 * @param whole as large and larger the picture is all it shows; in between it gives way to the sky by the size */
final case class MirrorFade(gone: Double, whole: Double) derives CanEqual {
  require(gone >= 0 && whole >= gone, s"mirrors fade from $whole pixels down to $gone: the first is to be the larger one")

  /** of the picture in what a glass shows */
  def shareAt(pixels: Double): Double = if (pixels >= whole) 1 else if (pixels <= gone) 0 else (pixels - gone) / (whole - gone)
}


object MirrorFade {
  val none: MirrorFade = MirrorFade(gone = 0, whole = 0)
}

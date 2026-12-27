package me.kright.prostor.inspector

/** as `ImDrawList` takes them: alpha, blue, green, red */
private[inspector] object FrameGraphColors {
  val background: Int = rgb(24, 26, 31)
  val card: Int = rgb(44, 48, 57)
  val stateTitle: Int = rgb(58, 64, 77)
  val edge: Int = rgb(82, 90, 106)
  val chosen: Int = rgb(255, 255, 255)
  val hovered: Int = rgb(170, 180, 200)
  val text: Int = rgb(226, 230, 238)
  val dim: Int = rgb(150, 158, 174)
  val nothing: Int = rgb(14, 15, 18)

  private val picture = (92, 158, 235)
  private val filled = (128, 142, 164)
  private val buffer = (112, 184, 140)
  private val continued = (230, 158, 70)
  private val shares = Array((0.0, (56, 68, 92)), (0.35, (150, 118, 48)), (0.7, (206, 112, 36)), (1.0, (216, 52, 44)))
  private val bands = Array((62, 74, 100), (66, 90, 84), (92, 74, 96), (96, 84, 62))

  /** From cold to hot, by the part of the frame a pass takes; the hottest from 30 % on. By the root: most passes are small. */
  def ofShare(share: Double): Int = {
    val heat = Math.sqrt(Math.min(share / 0.3, 1.0))
    var i = 1
    while (shares(i)._1 < heat) i += 1
    val ((from, a), (to, b)) = (shares(i - 1), shares(i))
    val part = (heat - from) / (to - from)
    rgb(mixed(a._1, b._1, part), mixed(a._2, b._2, part), mixed(a._3, b._3, part))
  }

  /** @param isBright one of what the mouse is over or what is chosen */
  def ofWire(from: FrameGraphCard, isContinued: Boolean, isBright: Boolean): Int = {
    val (red, green, blue) =
      if (isContinued) continued
      else if (from.picture != null) picture
      else if (from.states.exists(_.resource.image != null)) filled
      else buffer
    // not by alpha: many of them lie one on another
    if (isBright) rgb(red, green, blue) else rgb((red + 24) / 2, (green + 26) / 2, (blue + 31) / 2)
  }

  def ofBand(depth: Int): Int = {
    val (red, green, blue) = bands(depth % bands.length)
    rgb(red, green, blue)
  }

  private def mixed(a: Int, b: Int, part: Double): Int = Math.round(a + (b - a) * part).toInt

  private def rgb(red: Int, green: Int, blue: Int): Int = 0xff << 24 | blue << 16 | green << 8 | red
}

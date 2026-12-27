package me.kright.prostor.tone

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.view.{DisplayArea, Displays, HdrPicture, HiddenStrip}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** The images of a [[DisplayCanvas]] for one set of windows and one kind of picture; [[DisplayCanvas.make]] makes them.
 *
 * @param border  pixels of a window that are drawn beyond the edges of all of them, and shown nowhere
 * @param signals what each window is sent, or one for all
 * @param displays that are looked through: what their frames hide has a place in the picture. Null before it is known */
final class CanvasImages private[prostor](label: String, val windows: ArraySeq[DisplayArea], val samples: Int, val colorFormat: VulkanFormat, val scale: Double,
                                         val border: Int, val signals: ArraySeq[VulkanSignal], displays: Displays | Null)
                                        (using VulkanDevice) extends AutoCloseable {
  CanvasImages.requireScale(scale, label)
  CanvasImages.requireBorder(border, label)

  private val scope = new CloseableScope

  /** [[border]] in pixels of [[picture]] */
  val margin: Int = Math.round(border * scale).toInt

  /** of the windows in [[picture]] */
  val areas: ArraySeq[DisplayArea] = windows.map(_.scaled(scale).moved(margin, margin))

  /** of what is shown of [[picture]] */
  val shownWidth: Int = areas.map(area => area.x + area.width).max - margin
  val shownHeight: Int = areas.map(area => area.y + area.height).max - margin

  /** to the right of all that is shown, each with [[margin]] above and below */
  private[prostor] val strips: ArraySeq[HiddenStrip] = if (displays == null) ArraySeq.empty else hiddenBy(displays)
  private[prostor] val stripAreas: ArraySeq[DisplayArea] =
    DisplayArea.row(strips.map(strip => (strip.width, strip.height))).map(_.moved(shownWidth + 2 * margin, margin))

  val picture: HdrPicture = scope.addOrCloseScope(new HdrPicture(label,
    width = shownWidth + 2 * margin + strips.map(_.width).sum,
    height = (shownHeight +: strips.map(_.height)).max + 2 * margin,
    samples = samples,
    colorFormat = colorFormat))

  val shown: ArraySeq[VulkanImage] = imagesOf("shown", windows)

  /** what the tone draws, stretched into [[shown]] after it; those themselves at a scale of 1 */
  private[prostor] val toned: ArraySeq[VulkanImage] = if (scale == 1) shown else imagesOf("toned", areas)

  /** others like these */
  private[prostor] def changed(windows: ArraySeq[DisplayArea] = windows, samples: Int = samples, colorFormat: VulkanFormat = colorFormat, scale: Double = scale,
                              border: Int = border, signals: ArraySeq[VulkanSignal] = signals, displays: Displays | Null = displays): CanvasImages =
    new CanvasImages(label, windows, samples, colorFormat, scale, border, signals, if (displays != null && displays.fits(windows.size)) displays else null)

  private[prostor] def hiddenBy(displays: Displays): ArraySeq[HiddenStrip] = displays.hidden(areasOf(displays), margin)

  /** of each display in [[picture]] */
  private[prostor] def areasOf(displays: Displays): ArraySeq[DisplayArea] = displays.partsOf(windows).map(_.scaled(scale).moved(margin, margin))

  /** whether they have the places that these need */
  private[prostor] def hasPlacesFor(others: ArraySeq[HiddenStrip]): Boolean =
    strips.size == others.size && strips.indices.forall(i => strips(i).width == others(i).width && strips(i).height == others(i).height)

  private def imagesOf(name: String, areas: ArraySeq[DisplayArea]): ArraySeq[VulkanImage] = scope.closeOnFailure {
    areas.zipWithIndex.map { (area, i) =>
      scope(new VulkanImage(VulkanImageInfo(s"$label/$name/$i", signals(Math.min(i, signals.length - 1)).format, area.width, area.height, target = true)))
    }
  }

  override def close(): Unit = scope.close()
}


object CanvasImages {
  inline val leastScale = 0.25
  /** over it the stretching would leave out pixels */
  inline val greatestScale = 2.0
  inline val greatestBorder = 256

  private[prostor] def requireBorder(border: Int, who: String): Unit = {
    if (!(border >= 0 && border <= greatestBorder)) throw new IllegalArgumentException(s"$who: a border of $border pixels, and it is from 0 to $greatestBorder")
  }

  private[prostor] def requireScale(scale: Double, who: String): Unit = {
    if (!(scale >= leastScale && scale <= greatestScale)) {
      throw new IllegalArgumentException(s"$who: $scale pixels of the picture for one of a window, and it is from $leastScale to $greatestScale")
    }
  }
}

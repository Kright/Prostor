package me.kright.prostor.engine

import me.kright.prostor.tone.CanvasImages
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.vulkan.{VulkanFormat, VulkanPhysicalDevice}

import java.lang.Double as JavaDouble
import scala.collection.immutable.ArraySeq

/** What an app can do of [[AppSettings]], for a menu to offer that and no more.
 *
 * @param choosesLods whether `lodPixels` and `lodBand` are for it: not where the program has a rule for LODs of its own
 * @param hasRays     whether `rays` are for it: the app is made with them and the card can
 * @param hasMeshlets whether `cullsMeshlets` is for it: the app is made with them */
final class AppLimits(val card: VulkanPhysicalDevice, val choosesLods: Boolean = true, val hasRays: Boolean = false, val hasMeshlets: Boolean = false) {
  private val samplesOf: Map[VulkanFormat, ArraySeq[Int]] =
    HdrPicture.colorFormats.map(color => color -> HdrPicture.samplesOn(card, color).filter(_ <= AppLimits.mostSamples)).toMap

  val colors: ArraySeq[VulkanFormat] = HdrPicture.colorFormats.filter(samplesOf(_).nonEmpty)

  /** from 1 up; empty for a color that is not among [[colors]] */
  def samples(color: VulkanFormat): ArraySeq[Int] = samplesOf.getOrElse(color, ArraySeq.empty)

  /** What this device can do instead of settings that were chosen on another, or written by hand: as many samples as there are up to those asked for; a number out of its range is the nearest in it,
   * and what is no number, or has no nearest one, is that of `AppSettings()`. [[require]] takes the answer. Of `light`, `rays` and `eye` none can be out of its range. */
  def nearest(settings: AppSettings): AppSettings = {
    val usual = AppSettings()
    val color = if (colors.contains(settings.color)) settings.color else colors.head
    settings.copy(
      color = color,
      samples = samples(color).findLast(_ <= settings.samples).getOrElse(1),
      scale = AppLimits.within(settings.scale, CanvasImages.leastScale, CanvasImages.greatestScale, usual.scale),
      border = Math.clamp(settings.border, 0, CanvasImages.greatestBorder),
      rateLimit = if (settings.rateLimit > 0) Math.clamp(settings.rateLimit, AppLimits.leastRate, AppLimits.greatestRate) else 0,
      lodPixels = if (choosesLods) AppLimits.aboveZero(settings.lodPixels, usual.lodPixels) else usual.lodPixels,
      lodBand = if (choosesLods) AppLimits.within(settings.lodBand, 0, Double.MaxValue, usual.lodBand) else usual.lodBand)
  }

  /** `settings` with rays at the start only where they are cheap: a card that is not discrete, as that of the Steam Deck, may do them and is too weak. The player switches them on there. */
  def withRaysIfDiscrete(settings: AppSettings): AppSettings =
    if (card.discrete) settings else settings.copy(rays = settings.rays.copy(perPixel = 0))

  /** throws with the name of what cannot be */
  def require(settings: AppSettings): Unit = {
    def refuse(what: String): Nothing = throw new IllegalArgumentException(s"settings: $what")

    if (!colors.contains(settings.color)) refuse(s"color ${settings.color}, and $card draws into ${colors.mkString(", ")}")
    val possible = samples(settings.color)
    if (!possible.contains(settings.samples)) refuse(s"${settings.samples} samples of ${settings.color}, and $card draws with ${possible.mkString(", ")}")
    CanvasImages.requireScale(settings.scale, "settings")
    CanvasImages.requireBorder(settings.border, "settings")
    if (settings.rateLimit != 0 && !(settings.rateLimit >= AppLimits.leastRate && settings.rateLimit <= AppLimits.greatestRate)) {
      refuse(s"rateLimit ${settings.rateLimit}, and it is from ${AppLimits.leastRate} to ${AppLimits.greatestRate} frames a second, or 0 for none")
    }
    if (!choosesLods && (settings.lodPixels != AppSettings().lodPixels || settings.lodBand != AppSettings().lodBand)) {
      refuse(s"lodPixels ${settings.lodPixels} and lodBand ${settings.lodBand}, and the program has a rule for LODs of its own: change it there")
    }
    if (!(settings.lodBand >= 0 && settings.lodBand < Double.PositiveInfinity)) refuse(s"lodBand ${settings.lodBand}")
    if (!(settings.lodPixels > 0 && settings.lodPixels < Double.PositiveInfinity)) refuse(s"lodPixels ${settings.lodPixels}")
  }
}


private object AppLimits {
  /** of the culling of a scene */
  private inline val mostSamples = 8
  /** `FrameClock` takes 0.1 s for a stall */
  private inline val leastRate = 15.0
  private inline val greatestRate = 1000.0

  def within(value: Double, least: Double, most: Double, usual: Double): Double = if (JavaDouble.isFinite(value)) Math.clamp(value, least, most) else usual

  def aboveZero(value: Double, usual: Double): Double = if (value > 0 && JavaDouble.isFinite(value)) value else usual
}

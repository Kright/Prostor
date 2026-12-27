package me.kright.prostor.engine

import me.kright.prostor.light.{LampShadows, ShadowFilter, SunShadows}
import me.kright.prostor.vulkan.VulkanFormat

/** The picture and its shadows for the strength of a card, for the first line of a menu: `app.settings = app.limits.nearest(AppQuality.Light.of(app.settings))`. */
enum AppQuality(samples: Int, color: VulkanFormat, scale: Double, lodPixels: Double, sunSide: Int, lampMegabytes: Int, filter: ShadowFilter) derives CanEqual {
  /** for a card of a laptop */
  case Light extends AppQuality(samples = 2, VulkanFormat.B10G11R11Float, scale = 0.7, lodPixels = 2, sunSide = 1024, lampMegabytes = 32, ShadowFilter.Tent5)
  /** as [[AppSettings]] are at first */
  case Usual extends AppQuality(samples = 4, VulkanFormat.Rgba16Float, scale = 1, lodPixels = 1, sunSide = 2048, lampMegabytes = 128, ShadowFilter.Tent7)
  /** for a card with power to spare */
  case Finest extends AppQuality(samples = 8, VulkanFormat.Rgba16Float, scale = 1.5, lodPixels = 0.5, sunSide = 4096, lampMegabytes = 256, ShadowFilter.Tent7)

  /** those settings with this picture and these shadows; the eye, the display and what is switched off stay */
  def of(settings: AppSettings): AppSettings = {
    val light = settings.light.withFilter(filter)
    settings.copy(samples = samples, color = color, scale = scale, lodPixels = lodPixels, light = light.copy(
      sun = if (light.sun == null) null else light.sun.copy(side = sunSide),
      lamps = if (light.lamps == null) null else light.lamps.copy(megabytes = lampMegabytes)))
  }
}

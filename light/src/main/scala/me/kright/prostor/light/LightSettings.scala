package me.kright.prostor.light

/** How well [[LightMaps]] draw shadows and what that may take.
 *
 * @param sun        null for none
 * @param lamps      null for lamps without shadows
 * @param precise    boxes with finer ones, null for the common shadows there
 * @param lampPixels a lens as many pixels across, or fewer, is a point alone, one of twice as many no point yet; 0 for no points at all */
final case class LightSettings(sun: SunShadows | Null = SunShadows(),
                               lamps: LampShadows | Null = LampShadows(),
                               precise: PreciseShadows | Null = PreciseShadows(),
                               lampPixels: Double = 4) derives CanEqual {
  require(lampPixels >= 0 && lampPixels < 100, s"a lens is a point from $lampPixels pixels down: from 0 to 100")

  /** for all kinds of maps alike; with the penumbra of the sun lamps have the softest of theirs */
  def withFilter(filter: ShadowFilter): LightSettings = {
    val ofLamps = if (filter == ShadowFilter.Penumbra) ShadowFilter.Tent7 else filter
    copy(
      sun = if (sun == null) null else sun.copy(filter = filter),
      lamps = if (lamps == null) null else lamps.copy(filter = ofLamps),
      precise = if (precise == null) null else precise.copy(filter = ofLamps))
  }

  /** whether shaders are to have [[LightGlsl.penumbra]] */
  def hasPenumbra: Boolean = sun != null && sun.filter == ShadowFilter.Penumbra
}

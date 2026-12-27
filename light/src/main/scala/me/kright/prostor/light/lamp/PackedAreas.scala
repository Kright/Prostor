package me.kright.prostor.light.lamp

import me.kright.prostor.model.SeenArea


/** A [[SeenArea]] in 32 bits: 9 for each axis and an exponent of 2 for all three, as in RGB9E5. To 1/512 of the largest, but not finer than 0.06
 * mm². Something is never nothing, and more than 65 000 m² are as many. */
object PackedAreas {
  inline val bits = 9
  inline val exponentsBelow = 24
  private inline val most = (1 << bits) - 1

  def apply(area: SeenArea): Int = {
    val largest = Math.max(area.x, Math.max(area.y, area.z))
    if (largest == 0) return 0

    // the largest takes at least 256 units, but for the least exponent
    val exponent = Math.clamp(Math.getExponent(largest) - (bits - 1), -exponentsBelow, 31 - exponentsBelow)
    val unit = Math.scalb(1.0, exponent)
    def units(ofAxis: Double): Int = Math.clamp(Math.round(ofAxis / unit), if (ofAxis == largest) 1 else 0, most)

    units(area.x) | units(area.y) << bits | units(area.z) << 2 * bits | (exponent + exponentsBelow) << 3 * bits
  }
}

package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dPoint

import java.util.Locale

/** @param distance to the eye, of a view from afar to that with perspective; infinite for the background
 *  @param place    null for the background */
final case class SeenPixel(radiance: Radiance, distance: Double, place: Pga3dPoint | Null) derives CanEqual {
  def isBackground: Boolean = distance == Double.PositiveInfinity

  override def toString: String = {
    val light = "%.4g %.4g %.4g cd/m2".formatLocal(Locale.ROOT, radiance.r, radiance.g, radiance.b)
    if (isBackground) s"$light, the background"
    else light + ", %.3f m away, at %.3f %.3f %.3f".formatLocal(Locale.ROOT, distance, place.nn.x, place.nn.y, place.nn.z)
  }
}


object SeenPixel {
  given CanEqual[SeenPixel | Null, Null] = CanEqual.derived
}

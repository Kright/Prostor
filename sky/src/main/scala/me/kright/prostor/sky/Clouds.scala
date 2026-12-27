package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector

/** Heaped clouds over the viewer and a thin layer high above them. Plain numbers, which may be others in each frame: the sky goes over to them within a second.
 *
 * @param cover     the share of the sky they take, from 0 to 1
 * @param base      metres over the level of the sea, as `thickness` of the highest of them
 * @param wind      m/s, along the ground
 * @param seed      another one is another sky of the same kind, at once */
final case class Clouds(cover: Double = 0.4,
                        base: Double = 1300,
                        thickness: Double = 900,
                        wind: Pga3dVector = Pga3dVector(9, 0, 4),
                        seed: Int = 1,
                        high: HighClouds = HighClouds()) derives CanEqual {
  require(cover >= 0 && cover <= 1 && base > 0 && thickness > 0, s"$this: a cover from 0 to 1, a base and a thickness over 0")

  def isNone: Boolean = cover == 0 && high.cover == 0

  /** the height whose clouds stand where they are when the eye moves */
  private[sky] def middle: Double = base + 0.25 * thickness
}


object Clouds {
  /** a clear sky */
  val none: Clouds = Clouds(cover = 0, high = HighClouds(cover = 0))
}

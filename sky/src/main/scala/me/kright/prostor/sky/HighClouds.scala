package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector

/** Streaks of ice, through which the sun is seen: they cast no shadow. See [[Clouds]]. */
final case class HighClouds(cover: Double = 0.4,
                            height: Double = 9000,
                            wind: Pga3dVector = Pga3dVector(24, 0, 6)) derives CanEqual {
  require(cover >= 0 && cover <= 1 && height > 0, s"$this: a cover from 0 to 1 and a height over 0")
}

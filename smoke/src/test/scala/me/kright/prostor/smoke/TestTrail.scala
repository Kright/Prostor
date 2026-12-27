package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

/** behind a plane that flew along x at 100 m/s for 15 s and is at `head` now */
private[smoke] object TestTrail {
  val kind: SmokeKind = SmokeKind(radius = 0.4, rise = 0, spread = 0.3, life = 10, billows = 0.9, fineness = 0.25, turbulence = 0.2)
  val head: Pga3dPoint = Pga3dPoint(700, 400, 0)

  def behind(metres: Double): Pga3dPoint = head - Pga3dVector(metres, 0, 0)

  def motion(kind: SmokeKind = kind): SmokeMotion = {
    val motion = new SmokeMotion(4096)
    val source = motion.source(kind)
    val frames = 900
    for (i <- 0 to frames) {
      source.emit(behind((frames - i) / 0.6), Pga3dVector.zero, amount = 50)
      motion.advance(1.0 / 60)
    }
    motion
  }
}

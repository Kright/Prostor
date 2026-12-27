package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dVector

/** What turns with the first camera of a viewpoint. */
private[view] final class EyeAxes(viewpoint: Viewpoint) {
  private val before = viewpoint.groups(0).cameras(0)
  private val ahead = before.forward.normalizedByNorm
  private val side = EyeAxes.sideOf(before)
  private val above = Pga3dVector.crossRightHanded(side, ahead)

  /** a direction of the world as it was for that viewpoint, turned as `other` is; inline, for a call of it that HotSpot leaves is an object each frame */
  inline def of(direction: Pga3dVector, other: Viewpoint): Pga3dVector = {
    val camera = other.groups(0).cameras(0)
    EyeAxes.sum(camera.forward.normalizedByNorm, EyeAxes.sideOf(camera), direction antiDotI ahead, direction antiDotI side, direction antiDotI above)
  }
}


private object EyeAxes {
  private def sideOf(camera: Camera): Pga3dVector = Pga3dVector.crossRightHanded(camera.forward, camera.up).normalizedByNorm

  private def sum(ahead: Pga3dVector, side: Pga3dVector, byAhead: Double, bySide: Double, byAbove: Double): Pga3dVector = {
    val above = Pga3dVector.crossRightHanded(side, ahead)
    Pga3dVector(ahead.x * byAhead + side.x * bySide + above.x * byAbove, ahead.y * byAhead + side.y * bySide + above.y * byAbove,
      ahead.z * byAhead + side.z * bySide + above.z * byAbove)
  }
}

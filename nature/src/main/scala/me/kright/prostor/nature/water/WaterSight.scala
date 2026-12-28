package me.kright.prostor.nature.water

import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.nature.Land
import me.kright.prostor.view.Viewpoint

/** Tells whether any display shows water, by a few rays a frame to other pixels each time. So the world is not drawn once more for a mirror that hides behind a hill. */
private[nature] final class WaterSight(land: Land) {
  private var asked = 0
  private var sinceSeen = Int.MaxValue

  /** once a frame; true from the first ray that meets water until some seconds after the last one */
  def isSeen(viewpoint: Viewpoint): Boolean = {
    if (sinceSeen < Int.MaxValue) sinceSeen += 1
    for (_ <- FastRange(WaterSight.raysAtOnce)) if (meetsWater(viewpoint)) sinceSeen = 0
    sinceSeen < WaterSight.framesKept
  }

  private def meetsWater(viewpoint: Viewpoint): Boolean = {
    asked += 1
    val camera = viewpoint.groups(asked % viewpoint.groups.length).cameras(0)
    // the sequence of Roberts: evenly over a square, whenever one stops
    val way = camera.towards(asked * 0.7548776662466927 % 1.0, asked * 0.5698402909980532 % 1.0)
    val over = camera.eye.y - land.water
    if (over <= 0 || way.y >= 0) return false

    val far = over / -way.y
    if (far * way.norm > WaterSight.farthest) return false
    // from the water back to the eye, by halves: a hill in between hides it, a mound may be missed
    var share = 1.0
    while (share > WaterSight.nearest) {
      val ahead = far * share
      if (land.height(camera.eye.x + way.x * ahead, camera.eye.z + way.z * ahead) > camera.eye.y + way.y * ahead) return false
      share *= 0.7
    }
    true
  }
}


private[nature] object WaterSight {
  private inline val raysAtOnce = 4
  /** of the way to the water */
  private inline val nearest = 0.05
  private inline val framesKept = 120
  /** metres; beyond it the shore is seen in too little of the picture */
  private inline val farthest = 4000.0
}

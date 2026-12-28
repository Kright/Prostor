package me.kright.prostor.nature.ground

import me.kright.prostor.nature.Road

/** what the shader draws a road as; the number is what it reads */
private[nature] enum RoadPaint(val code: Int) derives CanEqual {
  case Path extends RoadPaint(0)
  case Ruts extends RoadPaint(1)
  case Asphalt extends RoadPaint(2)
  case LinedAsphalt extends RoadPaint(3)
}


private[nature] object RoadPaint {
  def of(road: Road): RoadPaint = {
    if (road.isPaved) if (road.hasLines) LinedAsphalt else Asphalt
    else if (road.hasLines) Ruts else Path
  }
}

package me.kright.prostor.nature.road

import me.kright.prostor.nature.Road

/** what a part of a bridge is drawn as; the number is what the shader reads */
private[nature] enum DeckKind(val code: Int) derives CanEqual {
  case Asphalt extends DeckKind(0)
  case LinedAsphalt extends DeckKind(1)
  case Boards extends DeckKind(2)
  case Concrete extends DeckKind(3)
}


private[nature] object DeckKind {
  def of(road: Road): DeckKind = if (!road.isPaved) Boards else if (road.hasLines) LinedAsphalt else Asphalt
}

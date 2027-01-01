package me.kright.prostor.nature

/** A number for a kind of plant by the place where it may stand: how many of it, how tall. The same for the same place, asked by several threads at once, a few times for each plant: it makes no garbage. */
trait KindByPlace {
  /** @param at what the land is there, to be read and not kept */
  def apply(kind: PlantKind, x: Double, z: Double, at: LandPoint): Double
}


object KindByPlace {
  /** the same everywhere */
  val one: KindByPlace = (_, _, _, _) => 1

  /** trees with needles are more higher up, others fewer */
  val needlesAbove: KindByPlace = (kind, _, _, at) => {
    val high = Math.clamp(at.height / 250, 0.0, 1.0)
    if (kind.isLow) 1 else if (kind.hasNeedles) 0.6 + 1.6 * high else 1.3 - high
  }
}

package me.kright.prostor.loading

/** Whole or not at all: for a world that has the memory, and to compare with. */
final class WholeWithin(radius: Double) extends StreamRule {
  override def grain(part: WorldPart, distance: Double, pixelAngle: Double): Double = if (distance < radius) 0 else Double.PositiveInfinity
}

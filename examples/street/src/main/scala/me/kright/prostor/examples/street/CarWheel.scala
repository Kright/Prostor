package me.kright.prostor.examples.street

/** @param x to the left */
final case class CarWheel(name: String, x: Double, z: Double) {
  def isFront: Boolean = z > 0
}

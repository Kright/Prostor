package me.kright.prostor.scenery.green

import me.kright.prostor.region.traffic.Traffic

/** The cars of a [[Traffic]] as they are in the scene, while the next step is reckoned. */
final class ShownCars(count: Int) {
  val x, y, z, rearX, rearZ, speed, slope: Array[Double] = new Array(count)
  /** -1 for one that is nowhere */
  val way: Array[Int] = Array.fill(count)(-1)
  val lives: Array[Int] = new Array(count)

  def copy(from: Traffic): Unit = {
    System.arraycopy(from.x, 0, x, 0, count)
    System.arraycopy(from.y, 0, y, 0, count)
    System.arraycopy(from.z, 0, z, 0, count)
    System.arraycopy(from.rearX, 0, rearX, 0, count)
    System.arraycopy(from.rearZ, 0, rearZ, 0, count)
    System.arraycopy(from.speed, 0, speed, 0, count)
    System.arraycopy(from.slope, 0, slope, 0, count)
    System.arraycopy(from.way, 0, way, 0, count)
    System.arraycopy(from.lives, 0, lives, 0, count)
  }
}

package me.kright.prostor.examples.islands

import me.kright.prostor.model.Placement

/** One street of houses, along +z turned by `yaw`. */
final case class Village(x: Double, z: Double, yaw: Double) {
  /** @return none where the ground is too steep or too near to the water
   *  @param aside to the right of the street
   *  @param yaw   of the thing, from that of the street */
  def at(along: Double, aside: Double, yaw: Double, ground: Archipelago): Option[Placement] = {
    val toX = x - Math.sin(this.yaw) * along - Math.cos(this.yaw) * aside
    val toZ = z + Math.cos(this.yaw) * along - Math.sin(this.yaw) * aside
    val height = ground.hills.height(toX, toZ)
    Option.when(height > 2.5 && ground.hills.normal(toX, toZ).y > 0.95)(Placement.at(toX, height, toZ, this.yaw + yaw))
  }
}

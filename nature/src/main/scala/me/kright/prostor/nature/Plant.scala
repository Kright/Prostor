package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint

/** One that stands in a wood.
 *
 * @param place of its foot
 * @param yaw   radians
 * @param scale of its kind: 0.7 to 1.3, times the `tallAt` of the look */
final class Plant(val kind: PlantKind, val place: Pga3dPoint, val yaw: Double, val scale: Double) {
  def height: Double = kind.height * scale

  def trunkRadius: Double = kind.trunkRadius * scale

  def crownRadius: Double = kind.crownRadius * scale

  override def toString: String = s"${kind.name} of ${height.round} m at ${place.x.round}, ${place.z.round}"
}

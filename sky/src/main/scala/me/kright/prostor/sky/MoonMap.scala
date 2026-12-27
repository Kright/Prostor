package me.kright.prostor.sky

import me.kright.arrayview.{ArrayView2d, ArrayView2dFlat}
import me.kright.gametools.pga3d.Pga3dVector

/** How bright the moon is from place to place, against the mean of its disc when it is full. Equal parts of the map are equal parts of the
 * moon (Lambert, 1772), and it goes 12 degrees over the edge of the near side, for the moon sways.
 *
 * @param brightness square; the first row is the north, the first column the west */
final class MoonMap(val brightness: ArrayView2d[Float]) {
  require(brightness.isSquare && brightness.shape0 > 1, s"a map of the moon is square, not ${brightness.shape0} to ${brightness.shape1}")

  /** @param place a unit vector in the axes of [[Moon.turn]] */
  def at(place: Pga3dVector): Double = {
    val last = brightness.shape0 - 1
    val row = Math.clamp(MoonMap.row(place, brightness.shape0), 0.0, last)
    val column = Math.clamp(MoonMap.column(place, brightness.shape0), 0.0, last)
    val north = Math.min(row.toInt, last - 1)
    val west = Math.min(column.toInt, last - 1)

    def along(row: Int): Double = brightness(row, west) + (brightness(row, west + 1) - brightness(row, west)) * (column - west)

    along(north) + (along(north + 1) - along(north)) * (row - north)
  }
}


object MoonMap {
  /** without a face */
  val even: MoonMap = {
    val brightness = ArrayView2dFlat[Float](2, 2)
    for (row <- 0 until 2; column <- 0 until 2) brightness(row, column) = 1
    new MoonMap(brightness)
  }

  /** degrees from the middle of the near side to the nearest edge of the map */
  val reach = 102.0

  /** the row of a place in a map of so many, in texels: 0 is the middle of the first */
  def row(place: Pga3dVector, side: Int): Double = texel(-place.z, place, side)

  def column(place: Pga3dVector, side: Int): Double = texel(place.y, place, side)

  /** from the middle of the map to its edge, in radii of the moon */
  private[sky] val halfWidth: Double = 2 * Math.sin(Math.toRadians(reach / 2))

  private def texel(aside: Double, place: Pga3dVector, side: Int): Double =
    (aside * Math.sqrt(2 / Math.max(1 + place.x, 1e-12)) / halfWidth + 1) * 0.5 * side - 0.5
}

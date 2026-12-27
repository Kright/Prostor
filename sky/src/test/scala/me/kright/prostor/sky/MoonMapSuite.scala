package me.kright.prostor.sky

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.pga3d.Pga3dVector
import org.scalatest.funsuite.AnyFunSuite

class MoonMapSuite extends AnyFunSuite {
  private val side = 64

  private def map(value: (Int, Int) => Double): MoonMap = {
    val brightness = ArrayView2dFlat[Float](side, side)
    for (row <- 0 until side; column <- 0 until side) brightness(row, column) = value(row, column).toFloat
    MoonMap(brightness)
  }

  test("the north of the moon is the top of its map, the east the right, the middle of the near side the middle") {
    val middle = Pga3dVector(1, 0, 0)
    assert(MoonMap.row(middle, side) == 31.5 && MoonMap.column(middle, side) == 31.5)
    assert(MoonMap.row(Pga3dVector(0, 0, 1), side) < 8 && MoonMap.column(Pga3dVector(0, 1, 0), side) > 56)
  }

  test("equal parts of the moon are equal parts of the map") {
    def texels(longitude: Double, latitude: Double): Double = {
      val step = 1e-4
      def place(dx: Double, dy: Double) = Star.towards(longitude + dx * step / Math.cos(latitude), latitude + dy * step)
      def slope(texel: Pga3dVector => Double, dx: Double, dy: Double) = (texel(place(dx, dy)) - texel(place(-dx, -dy))) / (2 * step)
      Math.abs(slope(MoonMap.row(_, side), 1, 0) * slope(MoonMap.column(_, side), 0, 1) - slope(MoonMap.row(_, side), 0, 1) * slope(MoonMap.column(_, side), 1, 0))
    }
    for (longitude <- -100 to 100 by 25; latitude <- -80 to 80 by 20) {
      assert(Math.abs(texels(Math.toRadians(longitude), Math.toRadians(latitude)) / texels(0, 0) - 1) < 1e-5, s"$longitude, $latitude")
    }
  }

  test("between texels it goes evenly, and the far side is the edge of the map, never something else") {
    val slope = map((row, column) => 2 * row + column)
    val place = Star.towards(0.3, -0.2)
    assert(Math.abs(slope.at(place) - (2 * MoonMap.row(place, side) + MoonMap.column(place, side))) < 1e-4)
    for (far <- Seq(Pga3dVector(-1, 0, 0), Star.towards(3.1, 0.01), Star.towards(-3.1, -0.01))) assert(slope.at(far) >= 0 && slope.at(far) <= 189)
  }
}

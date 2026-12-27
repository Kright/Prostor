package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.light.lamp.BeamSides

/** Light by direction in texels, on the CPU; [[BeamPictures]] brings it to the device.
 *
 * @param candela of the brightest texel
 * @param shares  of it, row after row from the top, each from the left; the numbers of an octahedron go around the axis in the same way
 * @param colors  of a picture in colour: the red, the green and the blue of each texel, times its share
 * @param isOctahedron light all around, and not a window ahead
 * @param outer   radians from the axis past which it is dark */
final class BeamPicture private(val candela: Double, val shares: Array[Float], val colors: Array[Float] | Null, val columns: Int, val rows: Int,
                                val isOctahedron: Boolean, val outer: Double) {
  /** towards a unit vector in the axes of the lamp, between four texels
   *
   * @param sides of a window */
  private[light] def share(toX: Double, toY: Double, toZ: Double, sides: BeamSides): Double = {
    if (isOctahedron) {
      val sum = Math.abs(toX) + Math.abs(toY) + Math.abs(toZ)
      val behind = Math.max(-toZ, 0) / sum
      val x = toX / sum
      val y = toY / sum
      share(column = (1 - x - Math.copySign(behind, x)) / 2 * (columns - 1), row = (1 - y - Math.copySign(behind, y)) / 2 * (rows - 1))
    }
    else if (toZ <= 0) 0
    else share(column = (sides.left - toX / toZ) / sides.width * columns - 0.5, row = (sides.top - toY / toZ) / sides.height * rows - 0.5)
  }

  private def share(column: Double, row: Double): Double = {
    // past its edge it is dark
    val x = Math.floor(Math.clamp(column, -1.0, columns.toDouble)).toInt
    val y = Math.floor(Math.clamp(row, -1.0, rows.toDouble)).toInt
    val right = column - x
    val below = row - y
    if (right > 1 || right < 0 || below > 1 || below < 0) 0
    else (texel(x, y) * (1 - right) + texel(x + 1, y) * right) * (1 - below) + (texel(x, y + 1) * (1 - right) + texel(x + 1, y + 1) * right) * below
  }

  private def texel(x: Int, y: Int): Double = if (x < 0 || y < 0 || x >= columns || y >= rows) 0 else shares(y * columns + x)
}


object BeamPicture {
  private[light] def window(candela: Pga3dVector => Double, color: (Pga3dVector => LampColor) | Null, sides: BeamSides, columns: Int, rows: Int): BeamPicture = {
    // the texels on the edge shine half of their width past it
    val outer = Math.atan(sides.widened(0.5 / columns, 0.5 / rows).corner)
    made(columns, rows, isOctahedron = false, outer, candela, color) { (column, row) =>
      Pga3dVector(sides.left - sides.width * (column + 0.5) / columns, sides.top - sides.height * (row + 0.5) / rows, 1).normalizedByNorm
    }
  }

  /** the texels on the edge look exactly along the folds, so both sides of a fold are equal */
  def octahedron(candela: Pga3dVector => Double, color: (Pga3dVector => LampColor) | Null, side: Int): BeamPicture = {
    def direction(column: Int, row: Int): Pga3dVector = folded(1 - 2.0 * column / (side - 1), 1 - 2.0 * row / (side - 1))

    val angles = for (row <- 0 until side; column <- 0 until side if candela(direction(column, row)) > 0)
      yield Math.acos(Math.clamp(direction(column, row).z, -1.0, 1.0))
    // a texel is the longest along its diagonal, in the middle of a face of the octahedron
    val outer = angles.maxOption.getOrElse(0.0) + 3 * Math.sqrt(2) * 2 / (side - 1)
    // a ball in place of nearly one: its maps are not drawn anew when it turns
    made(side, side, isOctahedron = true, if (outer > 2.6) Math.PI else outer, candela, color)(direction)
  }

  private def made(columns: Int, rows: Int, isOctahedron: Boolean, outer: Double, candela: Pga3dVector => Double, color: (Pga3dVector => LampColor) | Null)
                  (direction: (Int, Int) => Pga3dVector): BeamPicture = {
    val texels = Array.tabulate(columns * rows)(i => candela(direction(i % columns, i / columns)))
    texels.foreach(Beam.requireCandela)
    val most = texels.max
    val shares = texels.map(value => if (most > 0) (value / most).toFloat else 0f)
    val colors = if (color == null) null else new Array[Float](3 * shares.length)
    if (color != null && colors != null) for (i <- shares.indices if shares(i) > 0) {
      val ofTexel = color(direction(i % columns, i / columns))
      colors(3 * i) = (ofTexel.r * shares(i)).toFloat
      colors(3 * i + 1) = (ofTexel.g * shares(i)).toFloat
      colors(3 * i + 2) = (ofTexel.b * shares(i)).toFloat
    }
    new BeamPicture(most, shares, colors, columns, rows, isOctahedron, outer)
  }

  /** a place of the square [-1, 1]², +z in its middle */
  private def folded(x: Double, y: Double): Pga3dVector = {
    val z = 1 - Math.abs(x) - Math.abs(y)
    val behind = Math.max(-z, 0)
    Pga3dVector(x - Math.copySign(behind, x), y - Math.copySign(behind, y), z).normalizedByNorm
  }
}

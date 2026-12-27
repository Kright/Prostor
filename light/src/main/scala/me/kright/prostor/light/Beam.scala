package me.kright.prostor.light

import me.kright.gametools.mathutil.MathUtil
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.light.lamp.BeamSides
import me.kright.prostor.light.shadow.LampMap

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}

/** The light of a lamp by direction, in its own axes: it shines along +z with y up, and its left is +x.
 *
 * @param candela in the brightest direction
 * @param outer   radians from the axis to where there is no light any more; over π / 2 for what shines back too
 * @param picture null for a cone
 * @param sides   of the window of a picture ahead
 * @param shaderX with `shaderY` what the piece `candela` finds a direction by: of a cone the light is smooth over cosine × shaderX + shaderY from 0 to 1,
 *                of a window they are its `sides` as [[BeamSides.packed]], of an octahedron 0 */
final class Beam private(val candela: Double, val outer: Double, val picture: BeamPicture | Null, private[light] val sides: BeamSides,
                          private[light] val shaderX: Double, private[light] val shaderY: Double) {
  Beam.requireCandela(candela)

  /** where a map of its shadows, if that has one face, is to reach: the texels on the edge shine half of their width past the window, and a [[LampRow]] has its turn in 16 bits */
  private[light] val litSides: BeamSides = {
    val made = picture
    if (made == null || sides.width == 0 || LampMap.facesOf(Math.cos(outer + LampVolume.turnError)) > 1) BeamSides.none
    else {
      val turn = LampVolume.turnError * (1 + sides.corner * sides.corner)
      sides.widened(0.5 / made.columns + turn / sides.width, 0.5 / made.rows + turn / sides.height)
    }
  }

  /** candela, as the piece `candela` finds them for an eye
   *
   * @param toX of a unit vector in the axes of the lamp, as the others */
  def towards(toX: Double, toY: Double, toZ: Double): Double = {
    val made = picture
    if (made != null) candela * made.share(toX, toY, toZ, sides)
    else candela * MathUtil.smoothStep(toZ * shaderX + shaderY)
  }
}


object Beam {
  /** alike in all directions */
  def point(candela: Double): Beam = new Beam(candela, outer = Math.PI, picture = null, BeamSides.none, shaderX = 0, shaderY = 1)

  /** @param inner radians from the axis, all of the light to there
   * @param outer nothing from there on, smooth between them */
  def cone(candela: Double, inner: Double, outer: Double): Beam = {
    require(inner >= 0 && inner < outer && outer <= Math.PI, s"a cone of $inner to $outer radians from its axis")
    val sharpness = 1 / (Math.cos(inner) - Math.cos(outer))
    new Beam(candela, outer, picture = null, BeamSides.none, shaderX = sharpness, shaderY = -Math.cos(outer) * sharpness)
  }

  /** What falls into a window straight ahead: a headlamp. Its texels are even in tangents, as on a wall before the lamp.
   *
   * @param candela by a unit vector in the axes of the lamp; asked in the middle of each texel
   * @param width   radians from side to side, `height` from the bottom to the top
   * @param columns a power of two, as the rows will be
   * @param color   by the same vector, asked where there is light; the colour of a lamp is a factor over it. Null for one that is alike everywhere: a half of the price */
  def picture(candela: Pga3dVector => Double, width: Double, height: Double, columns: Int = 256, color: (Pga3dVector => LampColor) | Null = null): Beam = {
    window(candela, left = width / 2, right = width / 2, bottom = height / 2, top = height / 2, columns, color)
  }

  /** The same with a window that is not in the middle: a low beam has most of it below. Its map of shadows is as large as the window, so a narrow one has fine shadows.
   *
   * @param left radians from the axis to this side, as the others; negative for a window all on the other side of it */
  def window(candela: Pga3dVector => Double, left: Double, right: Double, bottom: Double, top: Double, columns: Int = 256,
             color: (Pga3dVector => LampColor) | Null = null): Beam = {
    require(Integer.bitCount(columns) == 1, s"$columns columns are not a power of two")
    val (x, y) = (BeamSides.packed(left, right), BeamSides.packed(bottom, top))
    val sides = BeamSides.ofPacked(x, y)
    val rows = 1 << Math.max(0, Math.ceil(Math.log(columns * sides.height / sides.width) / Math.log(2) - 1e-3).toInt)
    val made = BeamPicture.window(candela, color, sides, columns, rows)
    new Beam(made.candela, made.outer, made, sides, x, y)
  }

  /** The same all around, on an octahedron: 1.8 degrees a texel ahead for a `side` of 65.
   *
   * @param side odd, so that a texel lies on the axis */
  def around(candela: Pga3dVector => Double, side: Int = 65, color: (Pga3dVector => LampColor) | Null = null): Beam = {
    require(side >= 3 && side % 2 == 1, s"the side of an octahedron is odd and not $side")
    val made = BeamPicture.octahedron(candela, color, side)
    new Beam(made.candela, made.outer, made, BeamSides.none, shaderX = 0, shaderY = 0)
  }

  /** as the maker of a lamp has measured it, a file of IES LM-63, type C: [[IesFile]] */
  def ofIes(file: Path): Beam = {
    val measured = IesFile.read(Files.readString(file, StandardCharsets.ISO_8859_1), file.toString)
    around(measured.candela)
  }

  private[light] def requireCandela(candela: Double): Unit = {
    if (!(candela >= 0 && candela < Double.PositiveInfinity)) throw new IllegalArgumentException(s"a lamp of $candela candela")
  }
}

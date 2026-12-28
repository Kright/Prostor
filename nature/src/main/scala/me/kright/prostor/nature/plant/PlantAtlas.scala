package me.kright.prostor.nature.plant

import me.kright.prostor.model.Uv

/** Where what lies in the pictures of a plant: first the whole plant from all around, a row for each height of the eye; then bark and a bare twig; then two twigs with leaves, their tips at the lower edge. A sample on the edge of a triangle has a uv
 * beyond it: in this order it finds nothing there that is not of its own kind. */
private[nature] object PlantAtlas {
  inline val width = 1024
  inline val height = 2048
  /** of a twig and of the bark */
  inline val cell = 512
  inline val viewWidth = 128
  inline val viewHeight = 256
  inline val columns = 8
  inline val rows = 4
  /** v where the views end and the bark begins */
  inline val viewsTo = 0.5
  /** v from which on leaves are */
  inline val leavesFrom = 0.75
  /** radians that the eye is higher in the next row; the first is level */
  val rise: Double = Math.toRadians(25)

  /** @param u to the right, 0 to 1
   *  @param v from its root to its tip */
  def leafy(picture: Int, u: Double, v: Double): Uv = in(picture, leavesFrom, u, v)

  def bare(u: Double, v: Double): Uv = in(1, viewsTo, u, v)

  /** @param around once, 0 to 1; there is no seam
   *  @param along  0 to 1, and back for the next length of it */
  def bark(around: Double, along: Double): Uv = in(0, viewsTo, around, along)

  /** @param u to the right, 0 to 1
   *  @param v down */
  def view(column: Int, row: Int, u: Double, v: Double): Uv = Uv((column + u) / columns, viewsTo * (row + v) / rows)

  private def in(column: Int, from: Double, u: Double, v: Double): Uv =
    Uv((column + inside(u)) * cell / width, from + inside(v) * cell / height)

  /** some texels off the border, or the neighbour is seen in smaller mips */
  private def inside(share: Double): Double = 0.006 + 0.988 * share
}

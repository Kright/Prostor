package me.kright.prostor.loading

import scala.collection.immutable.ArraySeq

/** One of the forms that the squares of a [[CellWorld]] have.
 *
 * @param side     metres of a square
 * @param until    metres from the eye to which it is wanted, in place of the next coarser one
 * @param together so many squares along a side are made by one task as one model; each is still shown and hidden alone
 * @param isCached whether what was made is kept on the disk: for what takes longer to make than to read
 * @param name     for who reads of it, and for a program that tells forms of one side apart */
final case class CellForm(side: Double, until: Double = Double.PositiveInfinity, together: Int = 1, isCached: Boolean = false, name: String = "") derives CanEqual {
  require(side > 0 && until > 0 && together > 0, s"$together x $together squares of $side m, wanted to $until m")

  override def toString: String = if (name.isEmpty) f"$side%.0f m" else name
}


object CellForm {
  /** For a world as large as one likes: each side twice the one before, wanted to seven times its own, where a texel of 128 across a square is a pixel of 1 mrad.
   *
   * @param side of the finest
   * @param most of the coarsest, which has no end */
  def doubling(side: Double, most: Double, isCached: Boolean = false): ArraySeq[CellForm] = {
    val sides = ArraySeq.from(Iterator.iterate(side)(_ * 2).takeWhile(_ <= most))
    sides.map(of => CellForm(of, until = if (of == sides.last) Double.PositiveInfinity else 7 * of, isCached = isCached))
  }
}

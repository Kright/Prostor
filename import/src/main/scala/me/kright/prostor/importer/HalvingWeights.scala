package me.kright.prostor.importer

/**
 * A side of a level cut in half, rounded down: texel `i` of the smaller level covers `size / half` texels, so of an odd side it takes parts
 * of three: `2i`, `2i + 1` and `2i + 2`.
 */
final class HalvingWeights(val size: Int) {
  val half: Int = Math.max(size / 2, 1)
  private val odd: Boolean = size > 1 && size % 2 == 1

  /** of texels taken by one texel of the smaller level */
  val taps: Int = if (size == 1) 1 else if (odd) 3 else 2

  def apply(i: Int, tap: Int): Float =
    if (!odd) {
      1f / taps
    } else tap match {
      case 0 => (half - i).toFloat / size
      case 1 => half.toFloat / size
      case _ => (i + 1).toFloat / size
    }
}

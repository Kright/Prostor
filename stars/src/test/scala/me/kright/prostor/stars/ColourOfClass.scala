package me.kright.prostor.stars

/** B − V by the spectral class of the Henry Draper Catalogue. */
object ColourOfClass {
  /** The index the catalogue itself reckons with, page 13 of volume 96. */
  private val printed = Map(
    "B 0" -> -0.24, "B 1" -> -0.22, "B 2" -> -0.19, "B 3" -> -0.17, "B 5" -> -0.12, "B 8" -> -0.05, "B 9" -> -0.02,
    "A 0" -> 0.00, "A 2" -> 0.06, "A 3" -> 0.08, "A 5" -> 0.14, "F 0" -> 0.28, "F 2" -> 0.34, "F 5" -> 0.42, "F 8" -> 0.50, "G 0" -> 0.56)

  /** Kelvins of giants, which most of the bright stars of these classes are: van Belle and others, 2021, table 7. For the classes the catalogue
   * joins it is the middle one: K3 for its K2, M1, M4 and M6 for its Ma, Mb and Mc. */
  private val kelvins = Map("G 5" -> 4955, "K 0" -> 4692, "K 2" -> 4188, "K 5" -> 3902, "M A" -> 3730, "M B" -> 3472, "M C" -> 3134)

  /** A class without a number is of a star not seen well, often a double one of two classes. */
  def of(entry: DraperEntry): Double = {
    entry.spectralClass match {
      case known if printed.contains(known) => printed(known)
      case known if kelvins.contains(known) => ofKelvin(kelvins(known))
      case hot if hot.startsWith("O") => printed("B 0")
      case cold if "MNRS".contains(cold.take(1)) && cold.nonEmpty => ofKelvin(kelvins("M C"))
      case _ => entry.photographic.flatMap(photographic => entry.visual.map(photographic - _)).getOrElse(printed("G 0"))
    }
  }

  /** the inverse of what `Star` reckons with */
  private def ofKelvin(kelvins: Double): Double = {
    val b = 2.32 - 9200 / kelvins
    val c = 1.054 - 10_672 / kelvins
    (Math.sqrt(b * b - 4 * c) - b) / 2 / 0.92
  }
}

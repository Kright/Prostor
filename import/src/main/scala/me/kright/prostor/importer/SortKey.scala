package me.kright.prostor.importer

/** Sorts numbers by values without objects: a `Long` with the value as a `Float` above and the number below it. Equal values go by numbers. */
object SortKey {
  def of(value: Double, number: Int): Long = {
    // zeros of both signs are equal, and the bits of floats below zero go the wrong way
    val bits = java.lang.Float.floatToIntBits(value.toFloat + 0.0f)
    val ordered = bits ^ (bits >> 31 & Int.MaxValue)
    ordered.toLong << 32 | number
  }

  def number(key: Long): Int = key.toInt
}

package me.kright.prostor.scene

import java.util.Locale
import scala.collection.immutable.ArraySeq

/** numbers in the texts of [[SceneCounts]] and [[SceneExplanation]] */
private[prostor] object CountText {
  /** 1,234,567 */
  def of(count: Long): String = "%,d".formatLocal(Locale.ROOT, count)

  /** 1 object, 2 objects */
  def of(count: Long, what: String): String = s"${of(count)} $what${if (count == 1) "" else "s"}"

  /** three digits, never by a power of ten */
  def number(value: Double): String = {
    if (value.isInfinite) "infinitely many"
    // no zero with a sign
    else if (Math.abs(value) < 5e-5) "0.00"
    else if (Math.abs(value) >= 100) "%,.0f".formatLocal(Locale.ROOT, value)
    else if (Math.abs(value) >= 10) "%.1f".formatLocal(Locale.ROOT, value)
    else if (Math.abs(value) >= 0.1) "%.2f".formatLocal(Locale.ROOT, value)
    else "%.4f".formatLocal(Locale.ROOT, value)
  }

  /** 0.35 mm, 12 mm, 1.20 m */
  def metres(value: Double): String = if (Math.abs(value) < 0.1 && value != 0) s"${number(value * 1000)} mm" else s"${number(value)} m"

  /** joined by commas, without those that count nothing */
  def sentence(counts: ArraySeq[String]): String = counts.filterNot(_.startsWith("0 ")).mkString(", ")
}

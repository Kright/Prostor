package me.kright.prostor.osm

import me.kright.gametools.mathutil.FastRange

import java.text.Normalizer
import java.util.Locale

/** Names as people type them: without capitals, accents and what is no letter, "Saint-Étienne" as "saint etienne". */
private[osm] object PlainName {
  def of(text: String): String = {
    val result = new StringBuilder(text.length + 4)
    val letters = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).nn
    for (i <- FastRange(letters.length)) letters.charAt(i) match {
      case '\'' | '’' | '‘' | '`' | 'ʻ' | 'ʼ' =>
      case 'ß' => result ++= "ss"
      case 'æ' => result ++= "ae"
      case 'œ' => result ++= "oe"
      case 'þ' => result ++= "th"
      case 'ł' => result += 'l'
      case 'ø' => result += 'o'
      case 'đ' | 'ð' => result += 'd'
      case 'ı' => result += 'i'
      case c if Character.isLetterOrDigit(c) => result += c
      case c if Character.getType(c) == Character.NON_SPACING_MARK =>
      case _ => if (result.nonEmpty && result.last != ' ') result += ' '
    }
    result.toString.stripTrailing.nn
  }

  /** how many letters are wrong, missing, too many or in the place of their neighbour */
  def distance(a: String, b: String): Int = {
    var (last, row, next) = (new Array[Int](b.length + 1), Array.range(0, b.length + 1), new Array[Int](b.length + 1))
    for (i <- 1 to a.length) {
      next(0) = i
      for (j <- 1 to b.length) {
        next(j) = Math.min(Math.min(row(j), next(j - 1)) + 1, row(j - 1) + (if (a(i - 1) == b(j - 1)) 0 else 1))
        if (i > 1 && j > 1 && a(i - 1) == b(j - 2) && a(i - 2) == b(j - 1)) next(j) = Math.min(next(j), last(j - 2) + 1)
      }
      val free = last
      last = row
      row = next
      next = free
    }
    row(b.length)
  }
}

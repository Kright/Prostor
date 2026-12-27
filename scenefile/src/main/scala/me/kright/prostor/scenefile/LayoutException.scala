package me.kright.prostor.scenefile

/** A file of a layout that is refused.
 *
 * @param line from 1
 * @param text of that line, to the letter */
final class LayoutException(val file: String, val line: Int, val text: String, val problem: String, cause: Throwable | Null = null)
  extends RuntimeException(s"$file, line $line: $problem\n  ${if (text.length <= LayoutException.shown) text else text.substring(0, LayoutException.shown) + " …"}", cause)


private object LayoutException {
  private inline val shown = 400
}

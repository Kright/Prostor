package me.kright.prostor.bench.world

/** Which refresh of a display of a fixed rate shows a frame first: the first that begins after the GPU is done with it, one frame each.
 *
 * @param startNs of the refresh 0 */
final class Refreshes(val hz: Double, val startNs: Long) {
  val periodNs: Double = 1e9 / hz

  /** the first that begins at `timeNs` or later */
  def from(timeNs: Long): Long = Math.ceil((timeNs - startNs) / periodNs).toLong

  def beginNs(refresh: Long): Long = startNs + Math.round(refresh * periodNs)

  /** @param doneNs in the order of the frames */
  def showing(doneNs: Array[Long], count: Int): Array[Long] = {
    val shown = new Array[Long](count)
    var last = Long.MinValue
    for (frame <- 0 until count) {
      last = Math.max(last + 1, from(doneNs(frame)))
      shown(frame) = last
    }
    shown
  }
}

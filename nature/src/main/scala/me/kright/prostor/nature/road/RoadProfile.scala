package me.kright.prostor.nature.road

/** The height of a road through given heights: straight between them, with a curve on both sides of each, so that a crest stays where it was given and nowhere between two of them it is higher or lower than both.
 *
 * @param metres  along the road to each height; of a closed one the last is its length
 * @param heights of a closed one the last is the first */
private[nature] final class RoadProfile(metres: Array[Double], heights: Array[Double], isClosed: Boolean) {
  private val spans = metres.length - 1
  private val lengths = Array.tabulate(spans)(i => metres(i + 1) - metres(i))
  private val means = Array.tabulate(spans)(i => (heights(i + 1) - heights(i)) / lengths(i))
  /** At each of the heights, by Fritsch and Carlson: none on a crest and in a hollow, else between those of its two sides and at most three times the lesser. */
  private val grades = Array.tabulate(spans + 1) { i =>
    val before = if (i > 0) i - 1 else if (isClosed) spans - 1 else 0
    val after = if (i < spans) i else if (isClosed) 0 else spans - 1
    val (near, far) = (lengths(before), lengths(after))
    if (means(before) * means(after) <= 0) 0.0
    else 3 * (near + far) / ((near + 2 * far) / means(before) + (2 * near + far) / means(after))
  }

  def height(along: Double): Double = {
    val found = java.util.Arrays.binarySearch(metres, along)
    val i = Math.clamp(if (found < 0) -found - 2 else found, 0, spans - 1)
    val start = curve(i, grades(i))
    val end = curve(i, grades(i + 1))
    val straight = (means(i) * lengths(i) - (grades(i) * start + grades(i + 1) * end) / 2) / (lengths(i) - (start + end) / 2)
    val gone = along - metres(i)
    val left = metres(i + 1) - along
    if (gone < start) heights(i) + gone * (grades(i) + (straight - grades(i)) * gone / (2 * start))
    else if (left < end) heights(i + 1) - left * (grades(i + 1) + (straight - grades(i + 1)) * left / (2 * end))
    else heights(i + 1) - end * (grades(i + 1) + straight) / 2 - straight * (left - end)
  }

  /** metres from a point to where the span is straight: with more than a third the road could turn back on its way */
  private def curve(span: Int, grade: Double): Double = Math.min(lengths(span) / 3, RoadProfile.radius * Math.abs(means(span) - grade))
}


private[nature] object RoadProfile {
  /** metres, of a crest and a hollow where the points leave room for it, up to a tenth less: 3 m/s² at 30 m/s */
  private inline val radius = 300.0
}

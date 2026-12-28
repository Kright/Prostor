package me.kright.prostor.examples.islands

/** @param falling m/s, at the touch */
final class Landing(val falling: Double) {
  var secondsAgo = 0.0

  def words: String = f"${if (falling < 1) "a perfect landing" else if (falling < 2) "a good landing" else "a hard landing"}%s, $falling%.1f m/s down"
}

package me.kright.prostor.bench

/** @param what `GPU cull`, `CPU frame` */
final case class SeenChange(what: String, change: TimeChange) derives CanEqual {
  def text: String =
    f"$what%-40s ${change.before / 1e6}%.3f -> ${change.after / 1e6}%.3f ms, ${100 * change.share}%+.1f %% (from ${100 * change.low}%+.1f to ${100 * change.high}%+.1f)"
}

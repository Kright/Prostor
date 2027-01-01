package me.kright.prostor.sound

/** What is loud becomes less so, and all of it louder: a whole race for a player who plays at night.
 *
 * @param fromDb below the full output, by the mean square: what is quieter stays
 * @param ratio  so many decibels above it are left as one
 * @param byDb   louder, after that
 * @param attack seconds
 * @param release seconds */
final class Compressor(fromDb: Double = -30, ratio: Double = 3, byDb: Double = 6, attack: Double = 0.01, release: Double = 0.3) extends SoundEffect {
  require(ratio >= 1 && attack > 0 && release > 0, s"a ratio of 1 or more and times over 0 s, not $ratio, $attack and $release")

  private val pieceSeconds = Compressor.piece.toDouble / SoundBlock.rate
  private val rise = 1 - Math.exp(-pieceSeconds / attack)
  private val fall = 1 - Math.exp(-pieceSeconds / release)
  /** the level it goes by */
  private var levelDb = -120.0
  private var gain = 0.0

  /** it would need many times `attack` to find the level from silence, and be too loud until then */
  override def takeOver(leaving: SoundEffect): Unit = leaving match {
    case other: Compressor => levelDb = other.levelDb
    case _ =>
  }

  def process(left: Array[Float], right: Array[Float]): Unit = {
    var at = 0
    while (at < left.length) {
      var sum = 1e-12
      var i = at
      while (i < at + Compressor.piece) {
        sum += left(i) * left(i) + right(i) * right(i)
        i += 1
      }
      val now = 10 * Math.log10(sum / (2 * Compressor.piece))
      levelDb += (now - levelDb) * (if (now > levelDb) rise else fall)
      val next = SoundLevel.gain(byDb - Math.max(0.0, levelDb - fromDb) * (1 - 1 / ratio))
      val from = if (gain == 0) next else gain
      val step = (next - from) / Compressor.piece
      i = 0
      while (i < Compressor.piece) {
        val factor = (from + step * (i + 1)).toFloat
        left(at + i) *= factor
        right(at + i) *= factor
        i += 1
      }
      gain = next
      at += Compressor.piece
    }
  }
}


object Compressor {
  /** samples for which one level is reckoned */
  private inline val piece = 32
}

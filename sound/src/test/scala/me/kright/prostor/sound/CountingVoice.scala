package me.kright.prostor.sound

/** Two tones, and what it was asked. */
final class CountingVoice extends SoundVoice(controls = 1, outputs = 2) {
  var told = 0.0
  @volatile var isBroken = false
  @volatile var blocks = 0
  val rows = Vector.newBuilder[(Double, Double)]
  private var time = 0

  def write(row: Array[Double]): Unit = row(0) = told

  def render(block: SoundBlock): Unit = {
    blocks += 1
    rows += ((block.from(0), block.to(0)))
    for (i <- 0 until block.frames) {
      block.pascals(0)(i) = (0.02 * Math.sin(0.05 * time)).toFloat
      block.pascals(1)(i) = if (isBroken) Float.NaN else 0.01f
      time += 1
    }
  }
}

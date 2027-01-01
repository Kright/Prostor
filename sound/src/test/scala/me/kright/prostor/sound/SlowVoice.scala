package me.kright.prostor.sound

/** A tone whose thread stands still now and then. */
final class SlowVoice(everyBlocks: Int, seconds: Double) extends SoundVoice(controls = 0, outputs = 1) {
  private var blocks = 0

  def write(row: Array[Double]): Unit = ()

  def render(block: SoundBlock): Unit = {
    for (i <- 0 until block.frames) block.pascals(0)(i) = Math.sin(2 * Math.PI * 375 * i / SoundBlock.rate).toFloat
    blocks += 1
    if (blocks % everyBlocks == 0) Thread.sleep((1000 * seconds).toLong)
  }
}

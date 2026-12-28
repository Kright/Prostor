package me.kright.prostor.sound

/** A tone of 300 Hz from each output, and what it was asked. */
final class HummingVoice(controls: Int = 0, outputs: Int = 1) extends SoundVoice(controls, outputs) {
  var rowLength = -1
  var blocks = 0

  def write(row: Array[Double]): Unit = rowLength = row.length

  def render(block: SoundBlock): Unit = {
    for (output <- block.pascals; i <- 0 until block.frames)
      output(i) = (0.6 * Math.sin(2 * Math.PI * 300 * (blocks.toLong * block.frames + i) / SoundBlock.rate)).toFloat
    blocks += 1
  }
}

package me.kright.prostor.sound

/** The voice of `sound/README.md`: four strokes, four cylinders. */
final class Motor extends SoundVoice(controls = 1, outputs = 2) {
  var rpm = 800.0
  private var turn = 0.0

  def write(row: Array[Double]): Unit = row(0) = rpm / 60

  def render(block: SoundBlock): Unit = {
    var i = 0
    while (i < block.frames) {
      turn = (turn + (block.from(0) + (block.to(0) - block.from(0)) * i / block.frames) / SoundBlock.rate) % 1
      block.pascals(0)(i) = (0.3 * Math.sin(4 * Math.PI * turn)).toFloat
      block.pascals(1)(i) = (1.5 * Math.pow(Math.sin(4 * Math.PI * turn), 5)).toFloat
      i += 1
    }
  }
}

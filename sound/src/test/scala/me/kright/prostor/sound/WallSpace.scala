package me.kright.prostor.sound

/** throws all it gets back into the right ear within the block, half as loud as it was a metre away */
final class WallSpace(isNumber: Boolean = true) extends SoundSpace {
  private val back = new Array[Float](SoundBlock.frames)
  var busGain = 0.0

  def hear(heard: SpaceBlock): Unit = {
    busGain = heard.busGain
    for (i <- back.indices) back(i) += (0.5 * heard.metres * heard.busGain * heard.samples(i)).toFloat
    TwoSpeakers.hear(heard)
  }

  override def answer(listener: SpaceListener): Boolean = {
    for (i <- back.indices) {
      listener.right(i) += (if (isNumber) back(i) else Float.NaN)
      back(i) = 0
    }
    true
  }
}

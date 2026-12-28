package me.kright.prostor.sound

/** What a [[SoundVoice]] fills: a few milliseconds of each of its outputs. */
final class SoundBlock(controls: Int, outputs: Int) {
  /** the controls as the block begins; from here to [[to]] they go evenly */
  val from: Array[Double] = new Array[Double](controls)
  /** the controls as it ends */
  val to: Array[Double] = new Array[Double](controls)
  /** by output, [[SoundBlock.frames]] samples each, zeros at first: the pressure a metre away */
  val pascals: Array[Array[Float]] = Array.fill(outputs)(new Array[Float](SoundBlock.frames))

  /** the number of samples */
  inline def frames: Int = SoundBlock.frames
}


object SoundBlock {
  inline val frames = 256
  /** samples a second, of all that is mixed */
  inline val rate = 48000
  /** how long it lasts */
  inline val seconds = 256.0 / 48000
}

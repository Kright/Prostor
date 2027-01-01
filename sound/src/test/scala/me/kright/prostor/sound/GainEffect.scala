package me.kright.prostor.sound

/** so many times as loud, and it remembers whom it has taken over from */
final class GainEffect(times: Float) extends SoundEffect {
  var before: SoundEffect | Null = null

  def process(left: Array[Float], right: Array[Float]): Unit = for (ear <- Array(left, right); i <- ear.indices) ear(i) *= times

  override def takeOver(leaving: SoundEffect): Unit = before = leaving
}

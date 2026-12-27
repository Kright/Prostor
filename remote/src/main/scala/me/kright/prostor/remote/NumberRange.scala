package me.kright.prostor.remote

/** which numbers are shown as black and as white */
private[remote] final case class NumberRange(black: Double, white: Double) {
  def shareOf(value: Double): Double = (value - black) / (white - black)
}

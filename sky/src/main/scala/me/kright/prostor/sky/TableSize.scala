package me.kright.prostor.sky

private[sky] final case class TableSize(width: Int, height: Int) {
  def glsl: String = s"ivec2($width, $height)"
}

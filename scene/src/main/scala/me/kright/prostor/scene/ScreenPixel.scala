package me.kright.prostor.scene

/** of a [[SeenDisplay]], from the top left corner */
final case class ScreenPixel(x: Int, y: Int) derives CanEqual {
  override def toString: String = s"$x, $y"
}


object ScreenPixel {
  given CanEqual[ScreenPixel | Null, ScreenPixel | Null] = CanEqual.derived
}

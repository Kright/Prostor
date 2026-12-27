package me.kright.prostor.text

/** A letter as distances to its edge, `edge` on it and `steps` more for each texel inward, so it is sharp at any size.
 *
 * @param left of its first texel from where the letter begins; `top`, down from the line it stands on */
private[text] final case class LetterField(width: Int, height: Int, left: Int, top: Int, texels: Array[Byte])


private[text] object LetterField {
  /** texels of the size of a text. With 32 a pixel in 60 is off by a quarter and more when it is shown 40 pixels high, with 64 one in 200, with 96 no fewer. */
  inline val size = 64
  /** texels around a letter: for its dark edge */
  inline val reach = 8
  inline val edge = 128
  inline val steps = 16
}

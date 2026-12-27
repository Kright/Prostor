package me.kright.prostor.sky

import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

/** What the disc of the moon is multiplied by for an eye.
 *
 * @param lit  the part that the sun shines on
 * @param dark the light of the Earth on it */
private[sky] final case class MoonSeen(lit: Float, dark: Float, pad: Pad[8] = Pad()) derives GpuStruct


private[sky] object MoonSeen {
  val byNumbers: MoonSeen = MoonSeen(1, 1)

  /** of what an eye takes for white: a full moon, whose seas are half as bright, and its dark side */
  private inline val litShown = 0.9
  private inline val darkShown = 0.25

  /** By a real eye the moon is seen apart from the rest: the part of it that looks there is used to the moon, whatever the night around is.
   *
   * @param nits  cd/m² of the brightest of it, through the air
   * @param white cd/m² */
  def litShare(nits: Double, white: Double, adaptation: Double): Float = share(nits, litShown * white, adaptation)

  def darkShare(nits: Double, white: Double, adaptation: Double): Float = share(nits, darkShown * white, adaptation)

  /** in steps of 1 %, that an eye which gets used to the dark does not make another one every frame */
  private def share(nits: Double, most: Double, adaptation: Double): Float = {
    if (nits <= most) 1f else Math.exp(Math.rint(100 * adaptation * Math.log(most / nits)) / 100).toFloat
  }
}

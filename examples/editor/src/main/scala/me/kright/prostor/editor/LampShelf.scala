package me.kright.prostor.editor

import me.kright.prostor.scenefile.LayoutLamp

import scala.collection.immutable.ArraySeq

/** The lamps that Shift+A offers, as Blender does under "Light": warm ones that are seen at evening and by other lamps. By day they are not, as in life. */
private[editor] object LampShelf {
  private val cone = LayoutLamp(candela = 800, kelvin = 2700, inner = 0.5236, outer = 0.7854)
  private val bulb = LayoutLamp(candela = 100, kelvin = 2700)

  /** @param take gets it for a new thing */
  def choices(take: LayoutLamp => Unit): ArraySeq[MenuChoice] = ArraySeq(
    MenuChoice("lamp", "a cone, 800 cd", heading = "Light", otherNames = "spot light lantern cone")(take(cone)),
    MenuChoice("lamp all around", "100 cd", heading = "Light", otherNames = "point light bulb")(take(bulb)))
}

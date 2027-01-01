package me.kright.prostor.scenery

import me.kright.prostor.model.LinearColor

/** What one looks like, all its parts alike.
 *
 * @param isTold  whether the map tells the colour of its walls
 * @param isSight a church, a castle, a monument that is lit from below by night */
final case class HouseLook(style: HouseStyle, wall: LinearColor, isTold: Boolean, roof: RoofStuff, roofColor: LinearColor, isSight: Boolean) derives CanEqual


object HouseLook {
  /** walls and roof of one colour, no windows */
  def plain(color: LinearColor): HouseLook = HouseLook(HouseStyle.Blank, wall = color, isTold = true, RoofStuff.Paint, roofColor = color, isSight = false)
}

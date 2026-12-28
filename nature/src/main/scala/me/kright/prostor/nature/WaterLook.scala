package me.kright.prostor.nature

import me.kright.prostor.model.LinearColor

/** Between two frames all of it may change.
 *
 * @param deep    the colour of water without a bottom
 * @param shallow of what the light brings back from the first metres
 * @param clear   metres of depth at which some third of the bottom is still seen
 * @param longest metres between the crests of its longest waves, however hard the wind blows: 45 for a sea, 2 for a pond
 * @param foam    times as much of it at the shore, 0 for none
 * @param sand    of its bottom; null for that of the [[GroundLook]] around it
 * @param mirror  pixels for one of the display, each way, of the picture of all that stands over the water: it is drawn once more for this, where water is in sight. 0: it mirrors the sky alone
 * @param isShown false costs nothing */
final case class WaterLook(deep: LinearColor = LinearColor(0.004, 0.022, 0.036), shallow: LinearColor = LinearColor(0.045, 0.205, 0.190), clear: Double = 1.0, longest: Double = 45, foam: Double = 1,
                           sand: LinearColor | Null = null, mirror: Double = 0.5, isShown: Boolean = true) derives CanEqual {
  require(clear > 0 && clear <= 100, s"water is clear for 0 to 100 m, not $clear")
  require(longest >= 0.5 && longest <= 200, s"the longest waves are 0.5 to 200 m, not $longest")
  require(foam >= 0 && foam <= 4, s"0 to 4 times the foam, not $foam")
  require(mirror >= 0 && mirror <= 1, s"0 to 1 pixels of what is mirrored for one of the display, not $mirror")
}


object WaterLook {
  /** it costs nothing */
  val none: WaterLook = WaterLook(isShown = false)

  /** still and dark, brown over the mud */
  val pond: WaterLook = WaterLook(deep = LinearColor(0.008, 0.013, 0.007), shallow = LinearColor(0.030, 0.045, 0.018), clear = 0.6, longest = 1.5, foam = 0)
}

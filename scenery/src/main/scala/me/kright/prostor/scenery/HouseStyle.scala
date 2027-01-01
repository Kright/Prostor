package me.kright.prostor.scenery

import scala.collection.immutable.ArraySeq

/** How the walls of a house look: the numbers from which the shader makes its windows. Metres, but where it says otherwise.
 *
 * @param bay      of wall for a window, as near as whole numbers of them allow
 * @param wide     share of the bay that is glass
 * @param sill     from the floor to the glass
 * @param head     from the top of the glass to the next floor
 * @param recess   of the glass behind the wall
 * @param trim     width of the frame of stone around a window, 0 for none
 * @param bars     0 for one pane, 1 for a cross as in old windows, 2 for a post in the middle, 3 for a grid
 * @param infill   how bright the wall between a window and the one over it is, 1 as the rest: under 1 piers go up between the windows
 * @param band     height of a ledge at each floor, 0 for none
 * @param cornice  of the cornice under the roof
 * @param balconies the share of windows that have one */
enum HouseStyle(val stuff: WallStuff, val bay: Double, val wide: Double, val sill: Double, val head: Double, val recess: Double, val trim: Double, val bars: Int,
                val infill: Double = 1, val band: Double = 0, val cornice: Double = 0, val balconies: Double = 0) derives CanEqual {
  /** without windows: a wall to a neighbour, a chimney */
  case Blank extends HouseStyle(WallStuff.Plaster, bay = 3, wide = 0, sill = 1, head = 1, recess = 0, trim = 0, bars = 0)
  /** a town house of the 19th century */
  case OldPlaster extends HouseStyle(WallStuff.Plaster, bay = 2.7, wide = 0.40, sill = 0.85, head = 0.55, recess = 0.16, trim = 0.16, bars = 1, band = 0.16, cornice = 0.5)
  /** a palace, a ministry, a school of before the wars */
  case Palace extends HouseStyle(WallStuff.Ashlar, bay = 3.3, wide = 0.38, sill = 0.9, head = 0.7, recess = 0.24, trim = 0.22, bars = 1, band = 0.28, cornice = 0.8)
  case Brick extends HouseStyle(WallStuff.Brick, bay = 2.9, wide = 0.40, sill = 0.85, head = 0.55, recess = 0.14, trim = 0.06, bars = 2, cornice = 0.4)
  /** a block of large plates */
  case Panels extends HouseStyle(WallStuff.Panels, bay = 3.2, wide = 0.50, sill = 0.85, head = 0.45, recess = 0.08, trim = 0, bars = 2, balconies = 0.33)
  /** a block of flats of today */
  case Modern extends HouseStyle(WallStuff.Plaster, bay = 3.6, wide = 0.56, sill = 0.55, head = 0.35, recess = 0.12, trim = 0, bars = 2, balconies = 0.25)
  /** windows side by side all along, bands of wall between them */
  case Offices extends HouseStyle(WallStuff.Concrete, bay = 1.8, wide = 0.92, sill = 0.95, head = 0.55, recess = 0.08, trim = 0, bars = 0)
  /** nothing but glass, with darker glass before the floors */
  case Curtain extends HouseStyle(WallStuff.Glass, bay = 1.6, wide = 0.95, sill = 0.45, head = 0.45, recess = 0.02, trim = 0, bars = 0)
  /** a tower of the thirties: piers of stone from below to the top */
  case Piers extends HouseStyle(WallStuff.Ashlar, bay = 2.4, wide = 0.52, sill = 0.95, head = 0.45, recess = 0.22, trim = 0, bars = 2, infill = 0.55, cornice = 0.6)
  /** a house with a garden */
  case Cottage extends HouseStyle(WallStuff.Plaster, bay = 3.7, wide = 0.40, sill = 0.95, head = 0.55, recess = 0.12, trim = 0.09, bars = 2)
  case BrickCottage extends HouseStyle(WallStuff.Brick, bay = 3.6, wide = 0.46, sill = 0.9, head = 0.5, recess = 0.10, trim = 0.08, bars = 3)
  /** a house with a garden, of boards painted over */
  case Wooden extends HouseStyle(WallStuff.Boards, bay = 3.4, wide = 0.36, sill = 0.85, head = 0.5, recess = 0.08, trim = 0.13, bars = 3)
  /** beams with plaster between them */
  case Timbered extends HouseStyle(WallStuff.Timber, bay = 2.2, wide = 0.42, sill = 0.9, head = 0.55, recess = 0.08, trim = 0.10, bars = 1)
  /** a works, a store: a band of glass under the roof */
  case Hall extends HouseStyle(WallStuff.Sheets, bay = 5, wide = 0.8, sill = 2.6, head = 0.6, recess = 0.05, trim = 0, bars = 3)
  /** tall windows from the floor to the eaves, one storey whatever its height */
  case Church extends HouseStyle(WallStuff.Ashlar, bay = 5.2, wide = 0.30, sill = 2.6, head = 1.6, recess = 0.45, trim = 0.25, bars = 3, cornice = 0.6)
  /** walls and towers of a castle: a small hole here and there */
  case Fortress extends HouseStyle(WallStuff.Rubble, bay = 4.4, wide = 0.12, sill = 1.5, head = 0.9, recess = 0.4, trim = 0.15, bars = 0)
  /** a tower of a church, plain but for a narrow opening on each floor */
  case Belfry extends HouseStyle(WallStuff.Ashlar, bay = 3.6, wide = 0.22, sill = 1.2, head = 0.8, recess = 0.3, trim = 0.12, bars = 0, cornice = 0.5)
  /** a door beside a door */
  case Garages extends HouseStyle(WallStuff.Brick, bay = 3.2, wide = 0.78, sill = 0, head = 0.35, recess = 0.1, trim = 0, bars = 0)
  case Greenhouse extends HouseStyle(WallStuff.Glass, bay = 1.1, wide = 0.94, sill = 0.15, head = 0.05, recess = 0, trim = 0, bars = 0)
}


object HouseStyle {
  /** as constants, by the number of a style */
  val glsl: String = {
    def column(name: String, of: HouseStyle => Double): String =
      values.map(style => of(style).toFloat.toString).mkString(s"const float $name[${values.length}] = float[](", ", ", ");")

    ArraySeq(column("styleWide", _.wide), column("styleSill", _.sill), column("styleHead", _.head), column("styleRecess", _.recess), column("styleTrim", _.trim), column("styleInfill", _.infill),
      column("styleBand", _.band), column("styleCornice", _.cornice),
      values.map(_.stuff.ordinal).mkString(s"const int styleStuff[${values.length}] = int[](", ", ", ");"),
      values.map(_.bars).mkString(s"const int styleBars[${values.length}] = int[](", ", ", ");")).mkString("\n")
  }
}

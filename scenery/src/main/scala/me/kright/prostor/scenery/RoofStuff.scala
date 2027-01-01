package me.kright.prostor.scenery

import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.RoofMaterial

/** What lies on a roof, and the other plain surfaces of a house.
 *
 * @param color where the map tells none */
enum RoofStuff(val color: LinearColor) derives CanEqual {
  case Tiles extends RoofStuff(LinearColor(0.24, 0.085, 0.045))
  case Slates extends RoofStuff(LinearColor(0.07, 0.075, 0.085))
  /** sheets with standing seams */
  case Metal extends RoofStuff(LinearColor(0.16, 0.17, 0.175))
  /** green with age */
  case Copper extends RoofStuff(LinearColor(0.095, 0.145, 0.120))
  /** felt, gravel or foil on a flat roof */
  case Gravel extends RoofStuff(LinearColor(0.16, 0.155, 0.145))
  case Concrete extends RoofStuff(LinearColor(0.30, 0.29, 0.27))
  /** of one colour: eaves, posts, frames */
  case Paint extends RoofStuff(LinearColor(0.45, 0.43, 0.38))
  case Panes extends RoofStuff(LinearColor(0.05, 0.06, 0.065))
  case Lawn extends RoofStuff(LinearColor(0.06, 0.095, 0.03))
  case Gold extends RoofStuff(LinearColor(0.75, 0.50, 0.16))
}


object RoofStuff {
  def of(material: RoofMaterial): RoofStuff = material match {
    case RoofMaterial.Tiles | RoofMaterial.DarkTiles => Tiles
    case RoofMaterial.Slates | RoofMaterial.Shingles => Slates
    case RoofMaterial.Metal => Metal
    case RoofMaterial.Copper => Copper
    case RoofMaterial.Gold => Gold
    case RoofMaterial.Glass => Panes
    case RoofMaterial.Grass => Lawn
    case RoofMaterial.Concrete => Concrete
    case RoofMaterial.Felt | RoofMaterial.Thatch => Gravel
  }
}

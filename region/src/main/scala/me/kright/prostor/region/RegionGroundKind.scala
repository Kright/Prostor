package me.kright.prostor.region

/** What the ground is at a place, for one who walks or drives there.
 *
 * @param isPaved whether nothing grows on it */
enum RegionGroundKind(val isPaved: Boolean) derives CanEqual {
  /** of cars, a kerb lower than all around it */
  case Roadway extends RegionGroundKind(true)
  /** of all, without a kerb: living streets, streets for feet */
  case SharedWay extends RegionGroundKind(true)
  case Pavement extends RegionGroundKind(true)
  case Cycleway extends RegionGroundKind(true)
  /** also tracks, in its own surface */
  case Path extends RegionGroundKind(true)
  case Steps extends RegionGroundKind(true)
  case Square extends RegionGroundKind(true)
  case Parking extends RegionGroundKind(true)
  case Pier extends RegionGroundKind(true)
  /** broken stone under sleepers */
  case TrackBed extends RegionGroundKind(true)
  /** between tracks and beside them, wide at a station: old ballast, dirt, weeds */
  case RailwayLand extends RegionGroundKind(false)
  /** the yards of works: asphalt, unless its surface is told, with patches and dirt */
  case Industry extends RegionGroundKind(true)
  /** of a building site or a waste lot: earth, turned over, with weeds where it has lain long */
  case BareGround extends RegionGroundKind(false)
  case Playground extends RegionGroundKind(true)
  case Pitch extends RegionGroundKind(false)
  /** between houses, where nothing is told: a court in a dense town, gardens in a suburb */
  case Yard extends RegionGroundKind(false)
  case Garden extends RegionGroundKind(false)
  case Grass extends RegionGroundKind(false)
  case Park extends RegionGroundKind(false)
  case Meadow extends RegionGroundKind(false)
  case Field extends RegionGroundKind(false)
  case Wood extends RegionGroundKind(false)
  case Scrub extends RegionGroundKind(false)
  case Cemetery extends RegionGroundKind(false)
  case FlowerBed extends RegionGroundKind(false)
  case Wetland extends RegionGroundKind(false)
  case Sand extends RegionGroundKind(false)
  case Rock extends RegionGroundKind(false)
  /** a river, a lake, the sea, at the level of `RegionHeights.water` */
  case Water extends RegionGroundKind(false)
  /** narrow and shallow, a hand lower than the ground beside it */
  case Stream extends RegionGroundKind(false)
  /** of stone, with a rim */
  case Basin extends RegionGroundKind(false)
  /** nothing: the air beside the deck of a bridge */
  case Open extends RegionGroundKind(false)
}


object RegionGroundKind {
  given CanEqual[RegionGroundKind | Null, RegionGroundKind | Null] = CanEqual.derived

  def of(water: WaterKind): RegionGroundKind = water match {
    case WaterKind.Stream => Stream
    case WaterKind.Basin => Basin
    case _ => Water
  }

  /** null for what says too little of the ground */
  def of(area: AreaKind): RegionGroundKind | Null = area match {
    case AreaKind.Residential | AreaKind.Commercial | AreaKind.Bridge => null
    case AreaKind.Industrial => Industry
    case AreaKind.Construction => BareGround
    case AreaKind.Railway => RailwayLand
    case AreaKind.Farmland => Field
    case AreaKind.Meadow => Meadow
    case AreaKind.Wood => Wood
    case AreaKind.Scrub => Scrub
    case AreaKind.Rock => Rock
    case AreaKind.Wetland => Wetland
    case AreaKind.Park => Park
    case AreaKind.Cemetery => Cemetery
    case AreaKind.Grass => Grass
    case AreaKind.Garden => Garden
    case AreaKind.Sand => Sand
    case AreaKind.Square => Square
    case AreaKind.Roadway => Roadway
    case AreaKind.Parking => Parking
    case AreaKind.Playground => Playground
    case AreaKind.Pitch => Pitch
    case AreaKind.FlowerBed => FlowerBed
    case AreaKind.Pier => Pier
  }
}

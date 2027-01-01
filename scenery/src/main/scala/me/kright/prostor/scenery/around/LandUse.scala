package me.kright.prostor.scenery.around

import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.prostor.region.{GroundCover, GroundMap, RegionGroundKind}

/** What the land is used for, as it is seen from kilometres away.
 *
 * @param cover of what a region tells by its cells; null for what is known of the land around it, and for what is no ground */
enum LandUse(val cover: GroundCover | Null = null) derives CanEqual {
  /** each of its fields has its own colour */
  case Fields
  case Meadow
  case Lawn
  case Wood
  /** gardens and streets between houses */
  case Town
  /** halls and yards */
  case Works
  case Water
  case Road
  case Sand
  case Rock
  case Roof
  case WideRoof
  case Yard extends LandUse(GroundCover.Yard)
  case Asphalt extends LandUse(GroundCover.Asphalt)
  case Slabs extends LandUse(GroundCover.Slabs)
  case Gravel extends LandUse(GroundCover.Gravel)
  case Cinders extends LandUse(GroundCover.Cinders)
  case Industry extends LandUse(GroundCover.Works)
  case Waste extends LandUse(GroundCover.Waste)
  case Rubber extends LandUse(GroundCover.Rubber)
  case Turf extends LandUse(GroundCover.Turf)
  case Grass extends LandUse(GroundCover.Lawn)
  case Grassland extends LandUse(GroundCover.Meadow)
  case Crops extends LandUse(GroundCover.Field)
  case Scrub extends LandUse(GroundCover.Litter)
  case Beach extends LandUse(GroundCover.Sand)
  case Cliff extends LandUse(GroundCover.Rock)

  /** of the lamps that a town has in its streets, from 0 to 1
   *
   * @param built share of houses around */
  def lampLight(built: Double): Double = if (this == Asphalt || this == Slabs) 0.6 * smoothStep(0.01, 0.06, built) else 0
}


object LandUse {
  /** of a thing of a [[GroundMap]], null for what is unknown */
  def of(thing: Byte): LandUse | Null = ofThings(thing)

  private val ofThings: Array[LandUse | Null] = Array.tabulate(GroundMap.unknown + 1) {
    case GroundMap.roof => Roof
    case GroundMap.wideRoof => WideRoof
    case number => if (number < RegionGroundKind.values.length) of(RegionGroundKind.fromOrdinal(number)) else null
  }

  def of(kind: RegionGroundKind): LandUse = kind match {
    case RegionGroundKind.Roadway | RegionGroundKind.Parking => Asphalt
    case RegionGroundKind.SharedWay | RegionGroundKind.Pavement | RegionGroundKind.Square | RegionGroundKind.Pier | RegionGroundKind.Steps | RegionGroundKind.Open => Slabs
    case RegionGroundKind.Path | RegionGroundKind.Cycleway => Gravel
    case RegionGroundKind.TrackBed | RegionGroundKind.RailwayLand => Cinders
    case RegionGroundKind.Industry => Industry
    case RegionGroundKind.BareGround => Waste
    case RegionGroundKind.Playground => Rubber
    case RegionGroundKind.Pitch => Turf
    case RegionGroundKind.Yard => Yard
    case RegionGroundKind.Garden | RegionGroundKind.Grass | RegionGroundKind.Park | RegionGroundKind.Cemetery | RegionGroundKind.FlowerBed => Grass
    case RegionGroundKind.Meadow | RegionGroundKind.Wetland => Grassland
    case RegionGroundKind.Field => Crops
    case RegionGroundKind.Wood => Wood
    case RegionGroundKind.Scrub => Scrub
    case RegionGroundKind.Sand => Beach
    case RegionGroundKind.Rock => Cliff
    case RegionGroundKind.Water | RegionGroundKind.Stream | RegionGroundKind.Basin => Water
  }
}

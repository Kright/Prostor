package me.kright.prostor.region

import me.kright.gametools.mathutil.MathUtil
import me.kright.prostor.model.LinearColor
import me.kright.prostor.region.surface.DrySummer

/** What the ground is made of, by its look. The shader knows each by its number and draws its stones, blades and stains.
 *
 * @param color its mean, by which it is seen from afar */
enum GroundCover(val color: LinearColor) derives CanEqual {
  case Asphalt extends GroundCover(LinearColor(0.072, 0.072, 0.075))
  case Concrete extends GroundCover(LinearColor(0.21, 0.205, 0.19))
  case Setts extends GroundCover(LinearColor(0.125, 0.118, 0.110))
  /** plates of half a metre */
  case Slabs extends GroundCover(LinearColor(0.21, 0.200, 0.180))
  /** stones of 6 cm, light and dark, as pavements of Prague */
  case Mosaic extends GroundCover(LinearColor(0.20, 0.195, 0.185))
  case Gravel extends GroundCover(LinearColor(0.21, 0.185, 0.145))
  case Dirt extends GroundCover(LinearColor(0.15, 0.115, 0.078))
  case Sand extends GroundCover(LinearColor(0.32, 0.265, 0.18))
  case Lawn extends GroundCover(LinearColor(0.052, 0.092, 0.026))
  /** not mown */
  case Meadow extends GroundCover(LinearColor(0.080, 0.100, 0.034))
  /** under trees and bushes */
  case Litter extends GroundCover(LinearColor(0.050, 0.055, 0.024))
  case Field extends GroundCover(LinearColor(0.135, 0.125, 0.055))
  case Ballast extends GroundCover(LinearColor(0.115, 0.100, 0.085))
  /** a soft floor of colours, for children */
  case Rubber extends GroundCover(LinearColor(0.20, 0.085, 0.05))
  /** mown in stripes */
  case Turf extends GroundCover(LinearColor(0.050, 0.105, 0.030))
  /** what lies between houses: `v` says how dense a town it is, and by it there is more stone or more garden */
  case Yard extends GroundCover(LinearColor(0.10, 0.105, 0.065))
  case Steps extends GroundCover(LinearColor(0.23, 0.215, 0.19))
  /** of a kerb */
  case Granite extends GroundCover(LinearColor(0.25, 0.245, 0.235))
  /** large blocks, of a wall as well */
  case Ashlar extends GroundCover(LinearColor(0.19, 0.170, 0.135))
  case Planks extends GroundCover(LinearColor(0.17, 0.135, 0.095))
  case Flowers extends GroundCover(LinearColor(0.10, 0.07, 0.04))
  case Rock extends GroundCover(LinearColor(0.17, 0.155, 0.13))
  case CycleRed extends GroundCover(LinearColor(0.150, 0.060, 0.045))
  /** of works and garages: plots of asphalt, concrete and gravel, with dust and weeds */
  case Works extends GroundCover(LinearColor(0.110, 0.108, 0.098))
  /** earth with weeds, where one builds or has built */
  case Waste extends GroundCover(LinearColor(0.125, 0.110, 0.070))
  /** beside the tracks of a railway */
  case Cinders extends GroundCover(LinearColor(0.115, 0.100, 0.085))
  /** of a rail, and of the groove beside it by its tint */
  case Rail extends GroundCover(LinearColor(0.16, 0.155, 0.15))
  /** of lines on a street, worn by wheels */
  case Paint extends GroundCover(LinearColor(1, 1, 1))

  /** what a pixel of kilometres off sees of it, as the shader has it from near
   *
   * @param built   share of houses around a yard
   * @param at      by which one piece differs from another
   * @param dryness of [[DrySummer]] */
  def meanColor(built: Double, at: GroundPoint, dryness: Double): LinearColor = {
    val shade = 0.94 + 0.12 * Math.abs((at.x * 0.137 + at.z * 0.071) % 1)
    if (this != GroundCover.Yard) return DrySummer.tinted(color * shade, this, dryness)
    LinearColor.interpolate(DrySummer.tinted(GroundCover.garden, GroundCover.Yard, dryness), GroundCover.court, MathUtil.smoothStep(0.24, 0.40, built))
  }
}


object GroundCover {
  /** of a [[Yard]] where houses stand wide apart, and where they are dense */
  val garden: LinearColor = LinearColor(0.063, 0.082, 0.032)
  val court: LinearColor = LinearColor(0.142, 0.133, 0.118)

  def of(use: RegionGroundKind, surface: StreetSurface): GroundCover = use match {
    case RegionGroundKind.Open => Concrete
    case RegionGroundKind.Roadway | RegionGroundKind.Parking => paved(surface, Asphalt)
    case RegionGroundKind.SharedWay | RegionGroundKind.Square => paved(surface, Slabs)
    case RegionGroundKind.Pavement => Slabs
    case RegionGroundKind.Cycleway => if (surface == StreetSurface.Asphalt) CycleRed else paved(surface, Asphalt)
    case RegionGroundKind.Path => paved(surface, Gravel)
    case RegionGroundKind.Steps => Steps
    case RegionGroundKind.Pier => if (surface == StreetSurface.PavingStones) Planks else paved(surface, Planks)
    case RegionGroundKind.TrackBed => Ballast
    case RegionGroundKind.RailwayLand => Cinders
    case RegionGroundKind.Industry => if (surface == StreetSurface.Asphalt) Works else paved(surface, Works)
    case RegionGroundKind.BareGround => Waste
    case RegionGroundKind.Playground => Rubber
    case RegionGroundKind.Pitch => surface match {
      case StreetSurface.Asphalt | StreetSurface.Concrete => CycleRed
      case StreetSurface.Sand | StreetSurface.Dirt | StreetSurface.Gravel => Sand
      case _ => Turf
    }
    case RegionGroundKind.Yard => Yard
    case RegionGroundKind.Garden | RegionGroundKind.Grass | RegionGroundKind.Park | RegionGroundKind.Cemetery => Lawn
    case RegionGroundKind.Meadow | RegionGroundKind.Wetland => Meadow
    case RegionGroundKind.Field => Field
    case RegionGroundKind.Wood | RegionGroundKind.Scrub => Litter
    case RegionGroundKind.FlowerBed => Flowers
    case RegionGroundKind.Sand => Sand
    case RegionGroundKind.Rock => Rock
    case RegionGroundKind.Water | RegionGroundKind.Stream | RegionGroundKind.Basin => Ashlar
  }

  def paved(surface: StreetSurface, usual: GroundCover): GroundCover = surface match {
    case StreetSurface.Asphalt => Asphalt
    case StreetSurface.Concrete => Concrete
    case StreetSurface.Sett => Setts
    case StreetSurface.PavingStones => Slabs
    case StreetSurface.Gravel => Gravel
    case StreetSurface.Dirt => Dirt
    case StreetSurface.Sand => Sand
    case StreetSurface.Grass => Lawn
    case StreetSurface.Wood => Planks
    case StreetSurface.Metal => usual
  }
}

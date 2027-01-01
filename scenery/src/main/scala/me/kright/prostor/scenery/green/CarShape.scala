package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.model.{LinearColor, Mesh, Model}

import scala.collection.immutable.ArraySeq

/** Cars of a few hundred triangles, their zero on the road in the middle, their front along +z.
 *
 * @param share    of all cars that stand along a street
 * @param axles    where wheels are, along z
 * @param windowsFrom where the windows at the sides begin: a van has none behind
 * @param paint    null for the colour that the scale tells
 * @param isPublic painted as a [[Livery]], by the scale too */
enum CarShape(val share: Double, val length: Double, val stations: ArraySeq[CarStation], val axles: ArraySeq[Double], val wheelRadius: Double = 0.32, val windowsFrom: Double = Double.NegativeInfinity,
              val paint: LinearColor | Null = null, val isPublic: Boolean = false) derives CanEqual {
  case Hatchback extends CarShape(0.30, 4.1, ArraySeq(
    CarStation(-2.05, 0.28, 0.84, 0.84, 0.78, 0.55), CarStation(-1.98, 0.24, 0.96, 0.96, 0.84, 0.6), CarStation(-1.55, 0.22, 0.98, 1.42, 0.87, 0.6), CarStation(-0.3, 0.2, 0.96, 1.48, 0.88, 0.62),
    CarStation(0.35, 0.2, 0.94, 1.43, 0.88, 0.6), CarStation(1.12, 0.2, 0.92, 0.92, 0.87, 0.6), CarStation(1.85, 0.22, 0.84, 0.84, 0.82, 0.5), CarStation(2.05, 0.28, 0.72, 0.72, 0.76, 0.5)), ArraySeq(-1.22, 1.3))
  case Saloon extends CarShape(0.18, 4.7, ArraySeq(
    CarStation(-2.35, 0.29, 0.9, 0.9, 0.79, 0.55), CarStation(-2.28, 0.26, 1.0, 1.0, 0.85, 0.6), CarStation(-1.72, 0.22, 1.02, 1.02, 0.88, 0.6), CarStation(-0.95, 0.2, 0.98, 1.4, 0.89, 0.58), CarStation(-0.2, 0.2, 0.95, 1.45, 0.9, 0.62),
    CarStation(0.35, 0.2, 0.94, 1.41, 0.9, 0.6), CarStation(1.2, 0.2, 0.92, 0.92, 0.89, 0.6), CarStation(2.1, 0.22, 0.84, 0.84, 0.84, 0.5), CarStation(2.35, 0.28, 0.72, 0.72, 0.76, 0.5)), ArraySeq(-1.4, 1.42))
  case Estate extends CarShape(0.17, 4.65, ArraySeq(
    CarStation(-2.32, 0.29, 0.9, 0.9, 0.8, 0.55), CarStation(-2.26, 0.26, 1.0, 1.0, 0.86, 0.62), CarStation(-1.95, 0.24, 1.0, 1.4, 0.88, 0.62), CarStation(-0.3, 0.2, 0.97, 1.5, 0.9, 0.64),
    CarStation(0.35, 0.2, 0.95, 1.45, 0.9, 0.62), CarStation(1.2, 0.2, 0.93, 0.93, 0.89, 0.6), CarStation(2.1, 0.22, 0.85, 0.85, 0.84, 0.5), CarStation(2.32, 0.28, 0.73, 0.73, 0.76, 0.5)), ArraySeq(-1.36, 1.4))
  case Tall extends CarShape(0.21, 4.5, ArraySeq(
    CarStation(-2.25, 0.42, 0.95, 0.95, 0.82, 0.6), CarStation(-2.2, 0.32, 1.1, 1.1, 0.88, 0.65), CarStation(-1.85, 0.3, 1.1, 1.6, 0.92, 0.66), CarStation(-0.3, 0.27, 1.07, 1.68, 0.93, 0.68),
    CarStation(0.4, 0.27, 1.05, 1.62, 0.93, 0.66), CarStation(1.1, 0.27, 1.05, 1.05, 0.92, 0.6), CarStation(2.0, 0.3, 0.98, 0.98, 0.88, 0.5), CarStation(2.25, 0.29, 0.9, 0.9, 0.8, 0.5)), ArraySeq(-1.33, 1.36), wheelRadius = 0.36)
  case Van extends CarShape(0.09, 5.4, ArraySeq(
    CarStation(-2.7, 0.4, 1.15, 2.3, 0.93, 0.86), CarStation(-1.0, 0.3, 1.15, 2.36, 0.96, 0.88), CarStation(0.9, 0.3, 1.15, 2.33, 0.96, 0.88), CarStation(1.3, 0.3, 1.15, 2.2, 0.96, 0.82), CarStation(2.0, 0.3, 1.13, 1.13, 0.95, 0.7),
    CarStation(2.6, 0.32, 1.02, 1.02, 0.9, 0.6), CarStation(2.7, 0.36, 0.86, 0.86, 0.85, 0.5)), ArraySeq(-1.65, 1.75), wheelRadius = 0.35, windowsFrom = 0.8)
  case Small extends CarShape(0.05, 3.5, ArraySeq(
    CarStation(-1.75, 0.28, 0.88, 0.88, 0.74, 0.55), CarStation(-1.7, 0.25, 0.98, 0.98, 0.8, 0.6), CarStation(-1.4, 0.22, 0.98, 1.42, 0.81, 0.58), CarStation(-0.2, 0.2, 0.95, 1.5, 0.82, 0.6),
    CarStation(0.45, 0.2, 0.93, 1.42, 0.82, 0.58), CarStation(1.1, 0.2, 0.92, 0.92, 0.81, 0.55), CarStation(1.6, 0.22, 0.84, 0.84, 0.77, 0.5), CarStation(1.75, 0.28, 0.72, 0.72, 0.72, 0.5)), ArraySeq(-1.13, 1.17), wheelRadius = 0.29)
  case Bus extends CarShape(0, 12, ArraySeq(
    CarStation(-6.0, 0.4, 1.3, 2.85, 1.22, 1.16), CarStation(-5.8, 0.32, 1.3, 2.98, 1.26, 1.18), CarStation(-3, 0.3, 1.1, 3.0, 1.27, 1.18), CarStation(0, 0.3, 1.1, 3.0, 1.27, 1.18), CarStation(3, 0.3, 1.1, 3.0, 1.27, 1.18),
    CarStation(5.75, 0.32, 1.1, 2.98, 1.26, 1.16), CarStation(6.0, 0.4, 1.0, 2.8, 1.2, 1.1)), ArraySeq(-3.1, 3.3), wheelRadius = 0.48, isPublic = true)
  case Lorry extends CarShape(0, 7.6, ArraySeq(
    CarStation(1.9, 0.5, 1.4, 2.5, 1.1, 1.0), CarStation(2.6, 0.45, 1.4, 2.6, 1.12, 1.02), CarStation(3.6, 0.45, 1.35, 2.35, 1.12, 0.98), CarStation(3.8, 0.55, 1.2, 1.2, 1.08, 0.9)), ArraySeq(-2.2, 2.7), wheelRadius = 0.45, windowsFrom = 2.2)
  /** where the land has them so: [[TrafficCustom]] */
  case Taxi extends CarShape(0, 4.7, Saloon.stations, Saloon.axles, paint = LinearColor(0.78, 0.4, 0.01))
  /** the first piece of a tram, then those behind it: [[RakeShape]] */
  case TramHead extends CarShape(0, 9.6, ArraySeq(
    CarStation(-4.8, 0.3, 1.35, 3.3, 1.2, 1.12), CarStation(-4.6, 0.25, 1.35, 3.45, 1.24, 1.14), CarStation(-1.5, 0.22, 1.35, 3.5, 1.25, 1.15), CarStation(1.5, 0.22, 1.35, 3.5, 1.25, 1.15), CarStation(3.6, 0.22, 1.3, 3.45, 1.22, 1.1),
    CarStation(4.4, 0.25, 1.2, 3.0, 1.1, 0.95), CarStation(4.8, 0.35, 1.1, 2.2, 0.9, 0.8)), ArraySeq(-3.2, 3.0), wheelRadius = 0.3, isPublic = true)
  case TramMiddle extends CarShape(0, 9.6, ArraySeq(
    CarStation(-4.8, 0.3, 1.35, 3.3, 1.2, 1.12), CarStation(-4.6, 0.25, 1.35, 3.45, 1.24, 1.14), CarStation(-1.5, 0.22, 1.35, 3.5, 1.25, 1.15), CarStation(1.5, 0.22, 1.35, 3.5, 1.25, 1.15), CarStation(4.6, 0.25, 1.35, 3.45, 1.24, 1.14),
    CarStation(4.8, 0.3, 1.35, 3.3, 1.2, 1.12)), ArraySeq(-3.2, 3.2), wheelRadius = 0.3, isPublic = true)
  case TramTail extends CarShape(0, 9.6, ArraySeq(
    CarStation(-4.8, 0.35, 1.1, 2.2, 0.9, 0.8), CarStation(-4.4, 0.25, 1.2, 3.0, 1.1, 0.95), CarStation(-3.6, 0.22, 1.3, 3.45, 1.22, 1.1), CarStation(-1.5, 0.22, 1.35, 3.5, 1.25, 1.15), CarStation(1.5, 0.22, 1.35, 3.5, 1.25, 1.15),
    CarStation(4.6, 0.25, 1.35, 3.45, 1.24, 1.14), CarStation(4.8, 0.3, 1.35, 3.3, 1.2, 1.12)), ArraySeq(-3.0, 3.2), wheelRadius = 0.3, isPublic = true)

  /** once on the card, however many cars it is */
  val source: ModelSource = ModelSource(s"prostor-city/car/$this", version = CarShape.version)(_ => CarBuilder.model(this))

  /** Another model of the same: its lamps are lit at night. */
  val driven: ModelSource = ModelSource(s"prostor-city/driven car/$this", version = CarShape.version)(_ => CarBuilder.model(this, shade.part))

  /** a car as people have, and not a bus */
  def isSmall: Boolean = length < 6

  def shade: ContactShade = ContactShade(halfWidth, length / 2, isJoined = (front = this == TramMiddle || this == TramTail, back = this == TramHead || this == TramMiddle))

  def hasDarkSills: Boolean = this == Tall || this == Van

  def halfWidth: Double = stations.map(_.half).max
}


object CarShape {
  private inline def version = 8

  /** those that stand along kerbs */
  val standing: ArraySeq[CarShape] = ArraySeq.from(values).filter(_.share > 0)

  /** @param luck from 0 to 1 */
  def standing(luck: Double): CarShape = {
    var left = luck * standing.map(_.share).sum
    standing.find { shape =>
      left -= shape.share
      left <= 0
    }.getOrElse(Hatchback)
  }
}

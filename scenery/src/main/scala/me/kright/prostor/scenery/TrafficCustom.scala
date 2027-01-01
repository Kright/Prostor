package me.kright.prostor.scenery

import me.kright.prostor.region.{GeoBox, GeoPoint}
import me.kright.prostor.region.site.Chance
import me.kright.prostor.region.traffic.BoatKind

import scala.collection.immutable.ArraySeq

/** What a place is known for among all that drives and sails there.
 *
 * @param taxis the share of yellow ones among cars
 * @param buses their paints, one listed twice is seen twice as often; `trams` so too
 * @param boats all that sail at once around the eye */
final case class TrafficCustom(taxis: Double, buses: ArraySeq[Livery], trams: ArraySeq[Livery], boats: ArraySeq[BoatKind]) derives CanEqual


object TrafficCustom {
  import GeoBox.ofLand
  import Livery.*

  private val ofRivers = ArraySeq.tabulate(14)(i => if (i % 3 == 0) BoatKind.Ship else BoatKind.Launch)
  /** where canals are streets */
  private val ofCanals = ArraySeq.tabulate(48)(i => if (i % 6 == 0) BoatKind.WaterBus else if (i % 6 == 3) BoatKind.Launch else BoatKind.Gondola)

  private val venice = ofLand(45.36, 45.5, 12.28, 12.45)
  private val newYork = ofLand(40.4, 41, -74.3, -73.6)
  private val unitedStates = ofLand(24.5, 49, -125, -67)

  /** by boxes around towns, then around lands, coarse at borders: the first that has the place */
  private val painted: ArraySeq[(land: GeoBox, buses: ArraySeq[Livery], trams: ArraySeq[Livery])] = ArraySeq(
    (ofLand(49.9, 50.2, 14.2, 14.7), ArraySeq(WhiteRed, RedWhite), ArraySeq(RedCream, RedCream, RedWhite)),            // Prague
    (ofLand(44.6, 45.0, 20.2, 20.7), ArraySeq(RedWhite, WhiteBlue, WhiteRed), ArraySeq(RedWhite, RedCream, WhiteRed)), // Belgrade
    (ofLand(55.4, 56.1, 37.1, 38.0), ArraySeq(BlueWhite, LightBlue), ArraySeq(BlueWhite, WhiteBlue)),                  // Moscow
    (ofLand(59.7, 60.1, 29.9, 30.7), ArraySeq(LightBlue, WhiteBlue), ArraySeq(RedWhite, RedCream)),                    // Saint Petersburg
    (ofLand(-23.1, -22.7, -43.8, -43.0), ArraySeq(YellowWhite, WhiteBlue, WhiteGreen), ArraySeq(Silver)),              // Rio de Janeiro
    (ofLand(51.2, 51.7, -0.6, 0.4), ArraySeq(Red), ArraySeq(WhiteGreen)),                                              // London
    (ofLand(52.3, 52.7, 13.0, 13.8), ArraySeq(Yellow), ArraySeq(Yellow)),                                              // Berlin
    (ofLand(48.1, 48.3, 16.2, 16.6), ArraySeq(RedWhite), ArraySeq(RedWhite)),                                          // Vienna
    (ofLand(47.3, 47.7, 18.9, 19.4), ArraySeq(BlueWhite, LightBlue), ArraySeq(YellowWhite)),                           // Budapest
    (ofLand(38.6, 38.9, -9.3, -9.0), ArraySeq(YellowWhite), ArraySeq(YellowWhite)),                                    // Lisbon
    (venice, ArraySeq(WhiteGreen, Orange), ArraySeq(WhiteRed)),
    (ofLand(42.3, 43.2, 17.2, 18.6), ArraySeq(Orange), ArraySeq(Orange)),                                              // Dubrovnik
    (ofLand(45.7, 45.9, 15.8, 16.2), ArraySeq(BlueWhite), ArraySeq(BlueWhite)),                                        // Zagreb
    (unitedStates, ArraySeq(WhiteBlue), ArraySeq(Silver, WhiteBlue)),
    (ofLand(47.3, 55, 5.9, 15), ArraySeq(Red, WhiteRed, YellowWhite), ArraySeq(YellowWhite, RedWhite)))                // Germany

  /** where nobody has looked, one of these by lot */
  private val anywhere = ArraySeq(WhiteBlue, WhiteRed, WhiteGreen, YellowWhite, GreenCream, LightBlue, RedCream)

  /** @param place null for one that is nowhere */
  def at(place: GeoPoint | Null): TrafficCustom = if (place == null) TrafficCustom(taxis = 0, buses = ArraySeq(anywhere(0)), trams = ArraySeq(anywhere(0)), boats = ofRivers) else {
    val known = painted.find(_.land.contains(place))
    val lot = anywhere((Chance.of(Math.round(place.latitudeDegrees * 2) * 1000 + Math.round(place.longitudeDegrees * 2), "livery") * anywhere.length).toInt)
    TrafficCustom(
      taxis = if (newYork.contains(place)) 0.3 else if (unitedStates.contains(place)) 0.05 else 0,
      buses = known.fold(ArraySeq(lot))(_.buses),
      trams = known.fold(ArraySeq(lot))(_.trams),
      boats = if (venice.contains(place)) ofCanals else ofRivers)
  }
}

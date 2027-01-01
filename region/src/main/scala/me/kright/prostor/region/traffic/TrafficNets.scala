package me.kright.prostor.region.traffic

import me.kright.prostor.model.CellRange


/** Where all that moves goes, in some cells of a city.
 *
 * @param tracks of trams, `lines` of trains */
final class TrafficNets(val cells: CellRange, val streets: TrafficNet, val tracks: TrafficNet, val lines: TrafficNet, val paths: TrafficNet, val water: BoatWater)

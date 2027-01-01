package me.kright.prostor.scenery

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.model.Placement

/** A car that drives by itself, as it is shown now: [[TrafficLife.near]].
 *
 * @param number of all that may drive
 * @param life   how often that number has been given anew: with both of them it is the same car
 * @param place  its middle on the road, its front along +z. The scale tells its colour, so whoever draws the model there has the same car
 * @param length of what is around it, and the width, metres
 * @param model  with its lamps, which are lit by [[TrafficLife]] alone */
final case class TrafficCar(number: Int, life: Int, place: Placement, velocity: Pga3dVector, length: Double, width: Double, model: ModelSource)

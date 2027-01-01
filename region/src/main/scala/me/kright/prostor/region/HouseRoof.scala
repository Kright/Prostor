package me.kright.prostor.region

/** @param rise     metres from the eaves to the highest point; nothing to a flat one
 * @param fall     a unit vector to where a slope goes down: the ridge of a gabled roof lies across it
 * @param overhang metres that the eaves stand out
 * @param parapet  metres of the wall around a flat roof over that */
final case class HouseRoof(shape: RoofShape, rise: Double, fall: GroundPoint, overhang: Double = 0, parapet: Double = 0) derives CanEqual

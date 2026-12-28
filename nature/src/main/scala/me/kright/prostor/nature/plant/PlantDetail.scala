package me.kright.prostor.nature.plant

/** One version of a plant.
 *
 * @param keep     one of so many twigs, each larger, so the crown covers as much
 * @param sides    of the trunk
 * @param segments along a bough of a spruce
 * @param isFolded whether twigs are bent along their middle
 * @param trunk    times its thickness: 0.3 m are less than a pixel from 300 m on, and a crown without a trunk hangs in the air */
private[nature] final case class PlantDetail(keep: Int, sides: Int, segments: Int, isFolded: Boolean, trunk: Double = 1) derives CanEqual

package me.kright.prostor.nature.plant

/** One version of a plant.
 *
 * @param share    of its twigs: those of a lower rank. They are larger, so the crown covers about as much
 * @param sides    of the trunk, and of the boughs
 * @param segments along a bough of a spruce
 * @param rings    of a trunk: one of so many
 * @param leastBough metres of its radius; thinner ones are not there
 * @param trunk    times its thickness: 0.3 m are less than a pixel from 300 m on, and a crown without a trunk hangs in the air */
private[nature] final case class PlantDetail(share: Double, sides: Int, boughSides: Int, segments: Int, rings: Int, leastBough: Double, trunk: Double = 1) derives CanEqual

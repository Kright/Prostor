package me.kright.prostor.nature.plant

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.LinearColor

/** A bough of a spruce: a line with the picture of a flat bough along it, one half to each side, and one that hangs.
 *
 * @param at   its middle by the share of the length
 * @param side unit, level
 * @param half metres from the line to the edge */
private[nature] final class PlantFan(val at: Double => Pga3dPoint, val side: Pga3dVector, val half: Double, val picture: Int, val tint: LinearColor)

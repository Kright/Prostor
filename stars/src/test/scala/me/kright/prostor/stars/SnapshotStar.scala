package me.kright.prostor.stars

import me.kright.gametools.pga3d.Pga3dVector

/** A line of `stars.txt`.
 *
 * @param number of Henry Draper
 * @param colour B − V */
final case class SnapshotStar(number: Int, towards: Pga3dVector, magnitude: Double, colour: Double)

package me.kright.prostor.nature.plant

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.LinearColor

/** A square with the picture of a twig.
 *
 * @param way     from its root to its tip, unit
 * @param across  unit
 * @param size    of the square, metres
 * @param picture 0 or 1
 * @param clump   the middle of the twigs that grow with it: they are lit as a ball
 * @param rank    0 to 1 among these: a version of a plant has those below its share, so of each clump some stay */
private[nature] final class PlantTwig(val root: Pga3dPoint, val way: Pga3dVector, val across: Pga3dVector, val size: Double, val picture: Int, val clump: Pga3dPoint, val tint: LinearColor, val rank: Double)

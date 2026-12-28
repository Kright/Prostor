package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dBivector, Pga3dPoint}

/** How a [[Wheel]] stands on the ground.
 *
 * @param pressed   metres the leg is in
 * @param load      newtons
 * @param rolled    metres since the last step
 * @param bentAlong metres the tyre is bent ahead, and to the left
 * @param forque    all its forces and their moments, in the world */
final class WheelContact(val place: Pga3dPoint, val pressed: Double, val load: Double, val rolled: Double, val bentAlong: Double, val bentAside: Double, val forque: Pga3dBivector)

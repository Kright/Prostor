package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint

/** A round one of a [[RoadBridge]].
 *
 * @param foot   on the ground
 * @param height metres from there to the underside of the deck */
final case class BridgePier(foot: Pga3dPoint, height: Double, radius: Double) derives CanEqual

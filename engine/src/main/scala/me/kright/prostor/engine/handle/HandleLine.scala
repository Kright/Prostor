package me.kright.prostor.engine.handle

import me.kright.gametools.flatarray.FlatDoubleSerializer
import me.kright.gametools.pga3d.Pga3dPoint

/** A part of a [[PlaceHandle]].
 *
 * @param width  a share of the radius of a ring
 * @param paint  a number in the colours of [[HandleShapes]], whole
 * @param handle whose part it is, whole */
private[engine] final case class HandleLine(from: Pga3dPoint, to: Pga3dPoint, width: Double, opacity: Double, paint: Double, handle: Double) derives FlatDoubleSerializer

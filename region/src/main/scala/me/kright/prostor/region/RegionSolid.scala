package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatDoubleSerializer
import me.kright.gametools.pga3d.Pga3dPoint

/** Something upright and round that lets nobody through: a trunk, a post, a mast. What is long is several in a row.
 *
 * @param foot   the middle of its foot, y over the sea
 * @param height metres over that */
final case class RegionSolid(foot: Pga3dPoint, radius: Double, height: Double) derives CanEqual, FlatDoubleSerializer

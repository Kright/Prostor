package me.kright.prostor.importer.leaves

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

/**
 * A place of a surface and what is drawn there: the light by the normal, the texture by uv.
 *
 * @param area of the triangle it lies on
 */
final class ShownPoint(val place: Pga3dPoint, val normal: Pga3dVector, val u: Double, val v: Double, val area: Double)

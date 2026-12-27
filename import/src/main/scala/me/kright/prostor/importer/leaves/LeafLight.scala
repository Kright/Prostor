package me.kright.prostor.importer.leaves

import me.kright.gametools.pga3d.Pga3dVector

/**
 * What light finds on leaves: the sum of facing ⊗ normal by the area each shows, so by how much they look one way and are lit from another. Where
 * only fronts are seen the sum of the facings counts too.
 */
final class LeafLight(isTwoSided: Boolean) {
  private val sums = new Array[Double](12)

  /** @param weight below zero takes it away; a leaf turned over is one of the opposite facing */
  def add(facing: Pga3dVector, normal: Pga3dVector, weight: Double): Unit = {
    add(0, normal, weight * facing.x)
    add(3, normal, weight * facing.y)
    add(6, normal, weight * facing.z)
    if (!isTwoSided) add(9, facing, weight)
  }

  def set(light: LeafLight): Unit = System.arraycopy(light.sums, 0, sums, 0, sums.length)

  def normSquare: Double = {
    var result = 0.0
    var i = 0
    while (i < sums.length) {
      result += sums(i) * sums(i)
      i += 1
    }
    result
  }

  private def add(at: Int, vector: Pga3dVector, weight: Double): Unit = {
    sums(at) += weight * vector.x
    sums(at + 1) += weight * vector.y
    sums(at + 2) += weight * vector.z
  }
}

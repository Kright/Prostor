package me.kright.prostor.model

import me.kright.arrayview.ArrayView2d
import me.kright.gametools.matrix.{identityMatrix, given}

import java.lang.foreign.Arena
import scala.collection.mutable

/** Bakes the rests of [[AffineSplit]] into meshes: a mesh gets one copy for all rests that are equal within 1e-5, and none for identity. */
final class RestBaker(using Arena) {
  private val versions = mutable.HashMap.empty[Mesh, mutable.TreeMap[Double, (rest: ArrayView2d[Double], mesh: Mesh)]]

  def bake(mesh: Mesh, rest: ArrayView2d[Double]): Mesh = {
    val identity = identityMatrix(4)
    val baked = versions.getOrElseUpdate(mesh, mutable.TreeMap(RestBaker.mix(identity) -> (rest = identity, mesh = mesh)))
    val key = RestBaker.mix(rest)
    baked.range(key - RestBaker.reach, key + RestBaker.reach).valuesIterator.find(_.rest.equalsWithEps(rest, RestBaker.eps)) match {
      case Some(version) => version.mesh
      case None =>
        val result = mesh.transformed(rest)
        baked(key) = (rest = rest, mesh = result)
        result
    }
  }
}

object RestBaker {
  private inline val eps = 1e-5
  /** mixes of equal rests differ by less: there are 9 numbers, their weights are below 1 */
  private inline val reach = 9 * eps

  /** One number of a rest, near for near rests, so that a tree finds the few to compare: 20 000 rests of a mesh are compared in 0.1 s, not in 2. */
  private def mix(rest: ArrayView2d[Double]): Double = {
    var result = 0.0
    for (row <- 0 until 3; column <- 0 until 3) {
      result += rest(row, column) * Math.sin(1 + 3 * row + column)
    }
    result
  }
}

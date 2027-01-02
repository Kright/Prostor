package me.kright.prostor.nature.plant

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.{LinearColor, Mesh, Uv}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Triangles of one version of a plant, gathered one after another. */
private[nature] final class PlantMesh {
  val places: ArrayBuffer[Pga3dPoint] = ArrayBuffer.empty
  /** where the same points are when the next version is shown */
  val goals: ArrayBuffer[Pga3dPoint] = ArrayBuffer.empty
  val normals: ArrayBuffer[Pga3dVector] = ArrayBuffer.empty
  val uvs: ArrayBuffer[Uv] = ArrayBuffer.empty
  /** how much light comes there, times what a twig has of its own */
  val colors: ArrayBuffer[LinearColor] = ArrayBuffer.empty
  val triangles: ArrayBuffer[Int] = ArrayBuffer.empty

  def point(place: Pga3dPoint, goal: Pga3dPoint, normal: Pga3dVector, uv: Uv, color: LinearColor): Int = {
    places += place
    goals += goal
    normals += normal.normalizedByNorm
    uvs += uv
    colors += color
    places.size - 1
  }

  /** counter-clockwise */
  def quad(a: Int, b: Int, c: Int, d: Int): Unit = {
    triangles ++= Array(a, b, c)
    triangles ++= Array(a, c, d)
  }

  /** how far its points go at most along an axis, metres
   *
   * @param areLeaves else those of wood */
  def longestWay(areLeaves: Boolean): Double = places.indices.filter(i => (uvs(i).v > PlantAtlas.leavesFrom) == areLeaves).map { i =>
    val way = goals(i) - places(i)
    Math.max(Math.abs(way.x), Math.max(Math.abs(way.y), Math.abs(way.z)))
  }.maxOption.getOrElse(0.0)

  /** @param version of the plant: a corner of any but its pictures tells of it, and its way to the next */
  def mesh(name: String, ways: PlantWays, version: Int)(using Arena): Mesh = {
    val told = places.indices.map(i => if (uvs(i).v > PlantAtlas.viewsTo) ways.uv(uvs(i), goals(i) - places(i), version) else uvs(i))
    val made = Mesh(name, FlatArray.from(places.to(ArraySeq)), triangles.toArray, uvs = FlatArray.from(told.to(ArraySeq)), normals = FlatArray.from(normals.to(ArraySeq)))
    var i = -1
    made.colored { (_, _) =>
      i += 1
      colors(i)
    }
  }
}

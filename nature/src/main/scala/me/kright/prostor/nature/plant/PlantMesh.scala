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
  val normals: ArrayBuffer[Pga3dVector] = ArrayBuffer.empty
  val uvs: ArrayBuffer[Uv] = ArrayBuffer.empty
  /** how much light comes there, times what a twig has of its own */
  val colors: ArrayBuffer[LinearColor] = ArrayBuffer.empty
  val triangles: ArrayBuffer[Int] = ArrayBuffer.empty

  def point(place: Pga3dPoint, normal: Pga3dVector, uv: Uv, color: LinearColor): Int = {
    places += place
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

  def mesh(name: String)(using Arena): Mesh = {
    val made = Mesh(name, FlatArray.from(places.to(ArraySeq)), triangles.toArray, uvs = FlatArray.from(uvs.to(ArraySeq)), normals = FlatArray.from(normals.to(ArraySeq)))
    var i = -1
    made.colored { (_, _) =>
      i += 1
      colors(i)
    }
  }
}

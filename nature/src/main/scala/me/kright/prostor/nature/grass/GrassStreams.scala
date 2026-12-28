package me.kright.prostor.nature.grass

import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** Takes corners and triangles of a mesh of grass, one version after another. */
private[nature] final class GrassStreams(vertexCount: Int, indexCount: Int)(using Arena) {
  private val positions = PositionStream.allocate(vertexCount)
  private val surface = SurfaceStream.allocate(vertexCount)
  private val colors = ColorStream.allocate(vertexCount)
  private val indices = IndexStream.allocate(indexCount, vertexCount)
  private val lods = ArraySeq.newBuilder[MeshLod]
  private var vertices, corners, begun, versions = 0

  /** @return its number */
  def vertex(root: Sown, u: Double, v: Double, last: Double | Null = null): Int = {
    positions.set(vertices, root.x, 0, root.z)
    surface.setUv(vertices, u, v)
    surface.setNormal(vertices, Math.cos(root.turn), 0, Math.sin(root.turn))
    // not less than it is, or a version would lack a blade that is still seen
    val rank = Math.ceil(255 * Math.sqrt(root.rank)) / 255
    colors.set(vertices, LinearColor(rank, root.tone, root.tall), alpha = if (last == null) root.bent else last)
    vertices += 1
    vertices - 1
  }

  def triangle(a: Int, b: Int, c: Int): Unit = {
    indices(corners) = a
    indices(corners + 1) = b
    indices(corners + 2) = c
    corners += 3
  }

  def endVersion(): Unit = {
    // the distances of the node choose, not the error
    lods += MeshLod(begun, corners - begun, error = 0.01 * versions)
    begun = corners
    versions += 1
  }

  def mesh(name: String): Mesh = {
    require(vertices == vertexCount && corners == indexCount, s"$vertices corners of $vertexCount, $corners indices of $indexCount")
    new Mesh(name, positions, surface, hasTangents = false, colors, indices, lods.result())
  }
}

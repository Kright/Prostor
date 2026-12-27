package me.kright.prostor.importer

import me.kright.prostor.model.{IndexStream, PositionStream}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.{Arena, MemorySegment}
import scala.collection.immutable.ArraySeq

class MeshoptCallsSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private val positions = PositionStream.allocate(4)
  private val triangle = WideIndices.allocate(3)

  test("what would crash the native code is an exception") {
    refused("8 bytes, 12 are needed")(MeshoptCalls.optimizeVertexCache(WideIndices.allocate(2), triangle, vertexCount = 4))
    refused("not whole triangles")(MeshoptCalls.optimizeVertexCache(WideIndices.allocate(4), WideIndices.allocate(4), vertexCount = 4))
    refused("not whole triangles")(MeshoptCalls.optimizeVertexCache(triangle, WideIndices.allocate(0), vertexCount = 4))
    refused("32 bits only")(MeshoptCalls.generatePositionRemap(IndexStream.allocate(4, vertexCount = 4), positions))
    refused("12 bytes, 16 are needed")(MeshoptCalls.generatePositionRemap(triangle, positions))
    refused("on the heap") {
      MeshoptCalls.generatePositionRemap(IndexStream(MemorySegment.ofArray(new Array[Int](4)), wide = true), positions)
    }
    refused("do not hold 4 vertices of 12 bytes") {
      MeshoptCalls.simplify(triangle, triangle, positions, VertexField(triangle.memory, size = 12, stride = 12), weights = ArraySeq(1, 1, 1),
        flags = positions.memory, targetIndexCount = 3, options = 0)
    }
    refused("12 bytes, 16 are needed") {
      MeshoptCalls.buildMeshlets(triangle.memory, WideIndices.allocate(3), triangle.memory, triangle, positions, MeshletLimits.standard)
    }
    refused("12 bytes, 48 are needed")(MeshoptCalls.computeClusterBounds(triangle.memory, triangle, positions))
    refused("512 are the most")(MeshoptCalls.computeClusterBounds(summon[Arena].allocate(48, 4), WideIndices.allocate(3 * 513), positions))
  }

  test("a closed arena is an exception") {
    val arena = Arena.ofShared()
    val closed = WideIndices.allocate(4)(using arena)
    arena.close()
    refused("closed")(MeshoptCalls.generatePositionRemap(closed, positions))
  }

  private def refused(message: String)(call: => Any): Unit = {
    val error = intercept[IllegalArgumentException](call)
    assert(error.getMessage.nn.contains(message))
  }
}

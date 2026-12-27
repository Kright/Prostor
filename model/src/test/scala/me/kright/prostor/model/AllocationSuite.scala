package me.kright.prostor.model

import com.sun.management.ThreadMXBean
import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import java.lang.management.ManagementFactory
import scala.collection.immutable.ArraySeq

class AllocationSuite extends AnyFunSuite {
  private given Arena = Arena.ofAuto()

  private val mesh = TestMeshes.waves(cells = 100)

  test("triangles take the memory of their array and nothing else") {
    val arrayBytes = 20_000 * 9 * 8
    assertAllocatesBelow(arrayBytes + 200)(mesh.triangles(0))
  }

  test("filling streams takes no memory") {
    val positions = PositionStream.allocate(mesh.positions.size)
    val surface = SurfaceStream.allocate(mesh.positions.size)
    val indices = IndexStream.allocate(mesh.indices.size, mesh.positions.size)

    assertAllocatesBelow(200) {
      for (i <- FastRange(positions.size)) {
        positions(i) = mesh.positions(i)
        surface.setNormal(i, mesh.surface.normal(i))
        surface.setTangent(i, Pga3dVector(i, 1.0, 2.0), bitangentSign = -1.0)
        surface.setUv(i, mesh.surface.u(i), mesh.surface.v(i))
      }
      for (i <- FastRange(indices.size)) {
        indices(i) = mesh.indices(i)
      }
    }
  }

  test("placements multiplied and points placed take no memory") {
    val places = FlatArray.from(ArraySeq.tabulate(1000)(i => Placement(Pga3dMotor.addVector(Pga3dVector(i, 1, 2)), scale = 1.5)))
    val products = FlatArray[Placement](places.size)
    val points = FlatArray[Pga3dPoint](places.size)

    assertAllocatesBelow(200) {
      for (i <- FastRange(places.size)) {
        products(i) = places(0) * places(i)
        points(i) = places(i)(Pga3dPoint(1, 2, 3))
      }
    }
  }

  private def assertAllocatesBelow(limitBytes: Long)(action: => Any): Unit = {
    val threads = ManagementFactory.getThreadMXBean.asInstanceOf[ThreadMXBean]
    val runsUntilCompiled = 5000
    val leastBytes = Iterator.fill(runsUntilCompiled) {
      val before = threads.getCurrentThreadAllocatedBytes
      action
      threads.getCurrentThreadAllocatedBytes - before
    }.scanLeft(Long.MaxValue)(Math.min).find(_ < limitBytes)
    assert(leastBytes.nonEmpty, s"each of $runsUntilCompiled runs took $limitBytes bytes or more")
  }
}

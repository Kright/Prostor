package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.TestCameras
import me.kright.prostor.scene.cull.BlendedOrder
import me.kright.prostor.vulkan.struct.ThreadAllocations
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Random

class BlendedOrderAllocationSuite extends AnyFunSuite {
  test("sorting every frame allocates nothing") {
    val random = new Random(6)
    val objects = FlatArray.from(ArraySeq.fill(1000)(Pga3dPoint(0, 0, 0) + TestCameras.vector(random, 100)))
    val order = new BlendedOrder
    var fastest = Double.MaxValue
    val allocated = Seq.fill(300)(ThreadAllocations.during {
      for (i <- 0 until 20) {
        val started = System.nanoTime()
        order.sort(objects, eye = Pga3dPoint(i, 0, 0))
        fastest = Math.min(fastest, (System.nanoTime() - started) / 1e3)
      }
    })
    info(f"$fastest%.0f us for ${objects.size} objects")
    assert(allocated.takeRight(20).max < 1000, s"$allocated")
  }
}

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
  test("sorting every frame allocates nothing for an object") {
    val random = new Random(6)
    val objects = FlatArray.from(ArraySeq.fill(1000)(Pga3dPoint(0, 0, 0) + TestCameras.vector(random, 100)))
    val order = new BlendedOrder
    var fastest = Double.MaxValue
    val sorts = 20
    val allocated = Seq.fill(300)(ThreadAllocations.during {
      for (i <- 0 until sorts) {
        val started = System.nanoTime()
        order.sort(objects, eye = Pga3dPoint(i, 0, 0))
        fastest = Math.min(fastest, (System.nanoTime() - started) / 1e3)
      }
    })
    info(f"$fastest%.0f us for ${objects.size} objects")
    // not 0: `Arrays.sort` makes an array of 24 bytes for each of its partitions, some 15 here, and the compiler takes them away on some processors only
    assert(allocated.takeRight(20).max < sorts * objects.size, s"$allocated")
  }
}

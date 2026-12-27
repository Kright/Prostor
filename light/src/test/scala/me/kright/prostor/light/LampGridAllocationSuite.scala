package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.TestCameras
import me.kright.prostor.vulkan.struct.ThreadAllocations
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.mutable.ArrayBuffer
import scala.util.Random

class LampGridAllocationSuite extends AnyFunSuite {
  test("a frame in which a hundred lamps move and the viewpoint too allocates nothing once warm") {
    val lamp = Lamp(Beam.cone(1000, 0.5, 1), LampColor.white, reach = 40)
    val poses = Array.tabulate(400)(i => TestCameras.pose(new Random(i), limit = 200))
    val grid = new LampGrid
    val bytes = ArrayBuffer[Long]()
    while (bytes.size < 30 && !bytes.lastOption.exists(_ < 64)) {
      bytes += ThreadAllocations.during {
        for (frame <- 0 until 200) {
          var i = 0
          while (i < 100) {
            grid.put(i, lamp, poses(i + frame))
            i += 1
          }
          grid.update(Pga3dPoint(frame, 0, 0))
        }
      } / 200
    }
    info(s"bytes a frame: ${bytes.mkString(", ")}")
    assert(bytes.last < 64, "a frame")
  }
}

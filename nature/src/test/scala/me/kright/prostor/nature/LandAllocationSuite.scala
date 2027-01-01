package me.kright.prostor.nature

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.vulkan.struct.ThreadAllocations
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class LandAllocationSuite extends AnyFunSuite {
  private val land = Land(Lands.island(half = 2500, high = 300, seed = 7), water = 0)
    .withRoads(Road.dirt(Array(Pga3dPoint(-500, 0, 0), Pga3dPoint(0, 0, 100), Pga3dPoint(500, 0, 0))), Road.asphalt(Array(Pga3dPoint(0, 0, -300), Pga3dPoint(0, 0, 300)), bridges = ArraySeq(Bridge(Pga3dPoint(0, 0, -100), Pga3dPoint(0, 0, -50)))))
    .withPlots(Plot.rectangle(-200, -50, 100, 90, height = (x, _) => 100 + 0.1 * x))
  private val point = new LandPoint
  private val from = Pga3dPoint(0, 400, 0)
  private val way = Pga3dVector(0.3, -0.9, 0.2).normalizedByNorm
  private var sum = 0.0

  /** the least of many rounds: HotSpot takes its time */
  private def leastBytes(ask: Int => Unit): Long = (0 until 60).map(_ => ThreadAllocations.during {
    var i = 0
    while (i < 2000) {
      ask(i)
      i += 1
    }
  }).min

  test("a height, a floor, a point of the land, a ray and one who is not pushed make no garbage") {
    assert(leastBytes(i => sum += land.height(0.31 * i - 300, 0.1 * i)) == 0)
    assert(leastBytes { i =>
      land.at(0.31 * i - 300, 0.1 * i, point)
      sum += point.height
    } == 0)
    assert(leastBytes(i => if (i % 20 == 0) sum += land.hit(from, way, within = 500 + i)) == 0)
    val onBridge = land.roadLines(1).point(220)
    assert(land.floor(onBridge.x, onBridge.y, onBridge.z) > onBridge.y - 0.1)
    assert(leastBytes(i => sum += land.floor(onBridge.x + 0.001 * i, onBridge.y, onBridge.z)) == 0)
    assert(leastBytes { i =>
      land.floorAt(onBridge.x + 0.001 * i, onBridge.y, onBridge.z, point)
      sum += point.height
    } == 0)
    assert(leastBytes(_ => sum += land.push(onBridge, 0.5).x) == 0, "nothing to be pushed out of")
    assert(sum != 0)
  }
}

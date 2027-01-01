package me.kright.prostor.region

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.lang.management.ManagementFactory

class RegionGroundAllocationSuite extends AnyFunSuite {
  private val threads = ManagementFactory.getThreadMXBean.asInstanceOf[com.sun.management.ThreadMXBean]
  private val ground = new RegionGround(GroundTown.region, executor = null, GroundTown.solids)
  private val told = new RegionPoint
  private val places = Array.tabulate(1000)(i => Pga3dPoint((i * 37 % 960) - 480, GroundTown.land + 0.3, (i * 61 % 200) - 100))
  private val way = Pga3dVector(0.6, -0.1, 0.8).normalizedByNorm

  /** bytes for one of `places` after HotSpot has made its code */
  private def bytesOf(ask: Pga3dPoint => Unit): Double = {
    def all(): Unit = {
      var i = 0
      while (i < places.length) {
        ask(places(i))
        i += 1
      }
    }
    for (_ <- 0 until 300) all()
    var least = Double.PositiveInfinity
    for (_ <- 0 until 20) {
      val before = threads.getCurrentThreadAllocatedBytes
      all()
      least = Math.min(least, (threads.getCurrentThreadAllocatedBytes - before).toDouble / places.length)
    }
    least
  }

  test("a question for a floor, all of it or its height, for a shot and for what is known makes no garbage") {
    ground.await(0, 0, radius = 499)
    assert(bytesOf(place => ground.floorAt(place.x, place.y, place.z, told)) < 0.5)
    assert(bytesOf(place => told.height = ground.floor(place.x, place.y, place.z)) < 0.5)
    assert(bytesOf(place => told.height = ground.hit(place, way, within = 60)) < 0.5)
    assert(bytesOf(place => told.isBridge = ground.isKnown(place.x, place.z, radius = 60)) < 0.5)
  }

  test("a push makes no more than the place it returns") {
    ground.await(0, 0, radius = 499)
    assert(bytesOf(place => told.height = ground.push(place, 0.95).x) < 100)
  }
}

package me.kright.prostor.examples.city

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.examples.city.GroundTimes.*
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.osm.{OsmRegion, Place}
import me.kright.prostor.region.{RegionCell, RegionGround, RegionPoint, RegionSolid}
import me.kright.prostor.scenery.GreenLayer

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** What the ground of a town costs: to read a cell, to keep it, to ask it. `sbt "city/Test/runMain me.kright.prostor.examples.city.groundBenchmark prague"` */
@main def groundBenchmark(name: String): Unit = {
  val region = OsmRegion.open(Place.read(name), UserFolders.ofEngine.cache.resolve("osm"), println(_))
  val green = new GreenLayer(region)
  val squares = region.cells.cells

  def read(solids: RegionCell => ArraySeq[RegionSolid]): (RegionGround, Array[Double]) = {
    val ground = new RegionGround(region, executor = null, solids)
    (ground, squares.map(square => seconds(ground.await(square.middleX, square.middleZ, radius = 1))).toArray)
  }
  for (_ <- 0 until 2) read(green.solids)
  val (_, bare) = read(_ => ArraySeq.empty)
  val before = usedBytes
  val (ground, times) = read(green.solids)
  println(f"a cell is read in ${median(times) * 1e3}%.0f ms, the slowest in ${times.max * 1e3}%.0f ms; ${median(bare) * 1e3}%.0f and ${bare.max * 1e3}%.0f without solids of layers; it takes ${(usedBytes - before) / 1e6 / squares.length}%.1f MB")

  // four wheels of a car that goes through the town: a wheel asks near to where it asked before
  val random = new Random(1)
  val places = ArraySeq.fill(200)(Pga3dPoint((random.nextDouble() - 0.5) * 1600, 0, (random.nextDouble() - 0.5) * 1600)).flatMap { from =>
    val yaw = random.nextDouble() * 2 * Math.PI
    for (step <- 0 until 100; right <- Vector(-0.8, 0.8); ahead <- Vector(-1.3, 1.3)) yield {
      val (x, z) = (from.x + Math.cos(yaw) * (step * 0.1 + ahead) + Math.sin(yaw) * right, from.z + Math.sin(yaw) * (step * 0.1 + ahead) - Math.cos(yaw) * right)
      Pga3dPoint(x, ground.floor(x, 1000, z), z)
    }
  }.toArray
  val told = new RegionPoint
  val way = Pga3dVector(0.6, -0.02, 0.8).normalizedByNorm
  nanos("floor", places)(place => told.height = ground.floor(place.x, place.y, place.z))
  nanos("floorAt", places)(place => ground.floorAt(place.x, place.y, place.z, told))
  nanos("push of a car, 0.95 m", places)(place => told.height = ground.push(place, radius = 0.95).x)
  nanos("push of a walker, 0.3 m", places)(place => told.height = ground.push(place).x)
  nanos("hit within 100 m", places)(place => told.height = ground.hit(place + Pga3dVector(0, 1.5, 0), way, within = 100))
  nanos("buildingAt", places)(place => told.isBridge = ground.buildingAt(place) != null)
  nanos("isKnown within 100 m", places)(place => told.isBridge = ground.isKnown(place.x, place.z, radius = 100))
}


object GroundTimes {
  def seconds(work: => Unit): Double = {
    val from = System.nanoTime
    work
    (System.nanoTime - from) * 1e-9
  }

  def median(of: Array[Double]): Double = of.sorted.apply(of.length / 2)

  def usedBytes: Long = {
    for (_ <- 0 until 3) System.gc()
    Runtime.getRuntime.totalMemory - Runtime.getRuntime.freeMemory
  }

  def nanos(name: String, places: Array[Pga3dPoint])(ask: Pga3dPoint => Unit): Unit = {
    def all(): Unit = {
      var i = 0
      while (i < places.length) {
        ask(places(i))
        i += 1
      }
    }
    for (_ <- 0 until 20) all()
    val times = Array.fill(9)(seconds(all()) / places.length * 1e9)
    println(f"$name%-24s ${times.min}%6.0f ns")
  }
}

package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.camera.FlyingCamera

import scala.collection.immutable.ArraySeq

/** what a question to a land costs, one thread, microseconds */
@main def landBenchmark(): Unit = {
  val island = Lands.island(half = 2500, high = 300, seed = 7)
  val road = Road.dirt(Array(Pga3dPoint(230, 0, 268), Pga3dPoint(0, 0, 262), Pga3dPoint(-250, 0, 600), Pga3dPoint(-745, 0, 160), Pga3dPoint(60, 0, -430), Pga3dPoint(730, 0, 20)), isClosed = true)
  val land = Land(island, water = 0).withRoads(road, Road.path(Array(Pga3dPoint(205, 0, 230), Pga3dPoint(30, 0, 420))))
  val point = new LandPoint
  val count = 200_000
  val xs, zs = Array.tabulate(count)(i => 800 * Noise.value(i * 0.37, 5.1))
  var sum = 0.0

  def told(name: String)(ask: (Double, Double) => Double): Unit = {
    val rounds = for (_ <- 0 until 12) yield {
      val began = System.nanoTime()
      var i = 0
      while (i < count) {
        sum += ask(xs(i), zs(count - 1 - i))
        i += 1
      }
      (System.nanoTime() - began) / 1e3 / count
    }
    println(f"$name%-32s ${rounds.min}%.2f")
  }

  told("wild of an island")(island(_, _))
  told("height, with two roads")(land.height(_, _))
  told("at")((x, z) => { land.at(x, z, point); point.height })
  for (within <- Seq(20.0, 500.0)) told(f"hit from 2 m, within $within%.0f m") { (x, z) =>
    land.hit(Pga3dPoint(x, land.height(x, z) + 2, z), new FlyingCamera(Pga3dPoint(0, 0, 0), yaw = x, pitch = -0.02).forward, within)
  }
  val gorge = Land((x, _) => -26 * Math.exp(-x * x / 700)).withRoads(Road.asphalt(Array(Pga3dPoint(-900, 0, 0), Pga3dPoint(900, 0, 0)), bridges = ArraySeq(Bridge(Pga3dPoint(-48, 0, 0), Pga3dPoint(48, 0, 0)))))
  for ((where, across) <- Seq("on a bridge" -> 0.003, "beside its road" -> 0.02)) {
    told(s"height $where")((x, z) => gorge.height(0.05 * x, across * z))
    told(s"floor $where")((x, z) => gorge.floor(0.05 * x, 0, across * z))
  }
  println(s"checked $sum")
}

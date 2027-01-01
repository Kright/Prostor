package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.nature.plant.CrownTile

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
  val town = Array.tabulate(500)(i => Pga3dPoint(400 * Math.cos(i * Math.PI / 250), 0, 300 * Math.sin(i * Math.PI / 250)))
  for ((name, plot) <- Seq("4 corners" -> Plot.rectangle(-300, -200, 300, 200), "500" -> new Plot(town), "a ribbon of 8 km" -> Ribbon.plot))
    told(s"border of a plot, $name")((x, z) => Math.clamp(plot.fromBorder(x, z, within = 12), -12.0, 12.0))
  // a block of 52 m is asked for once
  for ((name, look) <- Seq("as it is" -> WoodsLook(), "by belts" -> WoodsLook.belts(foot = 0, top = 285, water = 0))) {
    val rounds = for (round <- 0 until 12) yield {
      val plan = new WoodsPlan(land, look)
      val began = System.nanoTime()
      for (i <- 0 until 900) plan.near(-780 + 52 * (i % 30) + 26, -780 + 52 * (i / 30) + 26, radius = 1)(tree => sum += tree.height)
      (System.nanoTime() - began) / 1e3 / 900
    }
    println(f"${s"a new block of a wood $name"}%-32s ${rounds.min}%.0f")
  }
  val belts = new WoodsPlan(land, WoodsLook.belts(foot = 0, top = 285, water = 0))
  val tiles = for (i <- 0 until 60) yield {
    val began = System.nanoTime()
    new CrownTile(belts, column = i % 2 - 1, row = i / 2 % 2 - 1).run()
    (System.nanoTime() - began) / 1e3
  }
  println(f"${"a tile of the crowns by belts"}%-32s ${tiles.min}%.0f")
  println(s"checked $sum")
}

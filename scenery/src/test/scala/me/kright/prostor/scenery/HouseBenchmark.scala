package me.kright.prostor.scenery

import me.kright.prostor.natives.UserFolders
import me.kright.prostor.osm.{OsmRegion, Place}
import me.kright.prostor.region.{GroundPoint, RegionCell}
import me.kright.prostor.scenery.houses.{HouseMaker, HouseMesh}

import java.lang.foreign.Arena
import java.lang.management.ManagementFactory

/** What the houses of a cell cost in each form: triangles, and ms of one core, which other programs beside do not count into. `prague`, one of the places that are loaded. */
@main def houseBenchmark(at: String): Unit = {
  val map = OsmRegion.open(Place.read(at), UserFolders.ofEngine.cache.resolve("osm"))
  val all = map.place.cells.cells
  val plans = all.indices.by(Math.max(1, all.length / 64)).map(i => map.cell(all(i))).toArray
  val clock = ManagementFactory.getThreadMXBean.nn

  def make(plan: RegionCell, detail: CellDetail): (triangles: Int, ms: Double) = {
    val from = clock.getCurrentThreadCpuTime
    val mesh = new HouseMesh(GroundPoint(plan.square.middleX, plan.square.middleZ))
    new HouseMaker(plan, detail, mesh).build()
    if (!mesh.isEmpty) mesh.mesh("houses")(using Arena.ofAuto().nn)
    (mesh.triangleCount, (clock.getCurrentThreadCpuTime - from) * 1e-6)
  }

  println(s"$at: ${plans.length} cells, ${plans.map(_.buildings.length).sum} houses, ${plans.map(_.buildings.length).max} at most")
  for (detail <- CellDetail.values) {
    for (_ <- 0 until 4) plans.foreach(make(_, detail))
    val made = plans.map(make(_, detail))
    println(f"$detail%-6s ${made.map(_.triangles).sum / made.length}%6d triangles a cell, ${made.map(_.triangles).max}%6d at most; ${made.map(_.ms).sum / made.length}%.1f ms, ${made.map(_.ms).max}%.1f at most")
  }
}

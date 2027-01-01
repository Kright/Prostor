package me.kright.prostor.region.traffic

import me.kright.prostor.model.CellRange
import me.kright.prostor.region.ListedCells.line
import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq

/** Streets of [[GridTown]] with cars, and with two tracks of a tram, for suites. */
object TrafficTown {
  val heights: RegionHeights = RegionHeights.level(20, waterLevel = 17)
  private val town = GridTown.region(rails = ArraySeq(28.5, 31.5).map(z => Rail.of(line((-430, z), (-20, z), (0, z), (200, z), (490, z)), RailKind.Tram)))
  val cells: CellRange = town.cells
  val plans: ArraySeq[RegionCell] = cells.cells.map(town.cell(_).copy(heights = heights, decks = BridgeDecks.none))

  def streets(isLeftHand: Boolean = false): TrafficNet = {
    val builder = new TrafficNetBuilder(cells, heights, isLeftHand)
    plans.foreach(builder.add)
    builder.result()
  }

  def tracks: TrafficNet = {
    val builder = new TrafficNetBuilder(cells, heights, isLeftHand = false, sharpest = 0.75)
    plans.foreach(builder.addTracks)
    builder.result()
  }

  def paths: TrafficNet = {
    val builder = new TrafficNetBuilder(cells, heights, isLeftHand = false, isOnFoot = true)
    plans.foreach(builder.addPaths)
    builder.result()
  }

  /** all alike */
  def cars(net: TrafficNet, count: Int): Traffic = {
    val traffic = new Traffic(net, count, onMetre = 1, front = Array.fill(count)(0.9), base = Array.fill(count)(2.6), length = Array.fill(count)(4.4), seed = 4)
    traffic.hiddenFrom = 300
    traffic.fill(0, 0)
    traffic
  }
}

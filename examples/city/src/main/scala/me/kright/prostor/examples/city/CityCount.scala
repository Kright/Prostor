package me.kright.prostor.examples.city

import me.kright.prostor.osm.{OsmId, OsmRegion}
import me.kright.prostor.region.RegionCell

import java.util.stream.IntStream
import scala.collection.immutable.ArraySeq

/** What a map has, by numbers. */
final class CityCount(val map: OsmRegion) {
  private val began = System.nanoTime()
  val plans: ArraySeq[RegionCell] = {
    val cells = map.place.cells.cells
    val plans = new Array[RegionCell](cells.length)
    IntStream.range(0, cells.length).nn.parallel().nn.forEach(i => plans(i) = map.cell(cells(i)))
    ArraySeq.unsafeWrapArray(plans)
  }
  val seconds: Double = (System.nanoTime() - began) * 1e-9
  /** of each cell once more, one after another */
  val aloneMs: ArraySeq[Double] = plans.map { plan =>
    val start = System.nanoTime()
    map.cell(plan.square)
    (System.nanoTime() - start) * 1e-6
  }

  def table: String = {
    val houses = plans.flatMap(_.buildings)
    // the streets of the margin are in two cells
    val streets = plans.flatMap(plan => plan.streets.filter(street => plan.contains(street.line.points(0))))
    val rails = plans.flatMap(plan => plan.rails.filter(rail => plan.contains(rail.line.points(0))))
    val spots = plans.flatMap(_.spots)
    val heights = map.heights
    val corners = for (i <- 0 to 200; k <- 0 to 200) yield heights.bed((i / 100.0 - 1) * map.place.halfX, (k / 100.0 - 1) * map.place.halfZ)
    ArraySeq(
      f"${map.place.name}: ${plans.length} cells in $seconds%.2f s side by side; one takes ${aloneMs.sum / aloneMs.length}%.0f ms alone, the longest ${aloneMs.max}%.0f ms",
      s"houses ${houses.map(_.whole).distinct.length}, bodies ${houses.length}, with a height ${houses.count(_.tags.contains("height"))}, with levels ${houses.count(_.tags.contains("building:levels"))}, with a roof ${houses.count(_.tags.contains("roof:shape"))}, the highest ${houses.sortBy(-_.height).take(3).map(house => s"${house.height.round} m ${OsmId.of(house.id)} ${house.tags.getOrElse("name", "")}").mkString(", ")}",
      s"  kinds: ${byNumber(houses.map(_.kind.toString))}",
      s"  roofs: ${byNumber(houses.map(_.roof.toString))}",
      s"streets, km: ${byLength(streets.map(street => street.kind.toString -> street.line.length))}; bridges ${streets.count(_.isBridge)}, tunnels ${streets.count(_.isTunnel)}, passages ${streets.count(_.isPassage)}",
      s"rails, km: ${byLength(rails.map(rail => rail.kind.toString -> rail.line.length))}",
      s"areas, ha: ${byLength(plans.flatMap(_.areas).map(area => area.kind.toString -> area.shape.area / 10))}",
      s"water, ha: ${byLength(plans.flatMap(_.waters).map(water => water.kind.toString -> water.shape.area / 10))}",
      s"rows, km: ${byLength(plans.flatMap(_.rows).map(row => row.kind.toString -> row.line.length))}",
      s"spots: ${byNumber(spots.map(_.kind.toString))}",
      f"ground from ${corners.min}%.0f to ${corners.max}%.0f m, water at ${map.heights.waterLevel}%.1f m",
    ).mkString("\n")
  }

  private def byNumber(names: ArraySeq[String]): String = names.groupBy(identity).toVector.sortBy(-_(1).length).map((name, all) => s"$name ${all.length}").mkString(", ")

  private def byLength(lengths: ArraySeq[(String, Double)]): String =
    lengths.groupMapReduce(_(0))(_(1))(_ + _).toVector.sortBy(-_(1)).map((name, sum) => f"$name ${sum / 1000}%.1f").mkString(", ")
}

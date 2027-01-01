package me.kright.prostor.examples.city

import me.kright.prostor.model.WorldCell
import me.kright.prostor.region.traffic.{TrafficNet, TrafficNetMaker}
import me.kright.prostor.region.{DataHash, DrivingSide, GeoPoint, Region}
import me.kright.prostor.scenery.{CellDetail, LayerHash, SceneryLayer, TrafficCustom}

import java.util.stream.IntStream
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*

/** Hashes of what the layers make of a city, without a card: one for each layer and form, and one for each net that somebody drives on. So one sees which of them a change has touched. */
final class CityMeshes(region: Region) {
  private val cells = region.cells.cells.sortBy(cell => (cell.iz, cell.ix))
  private val layers = SceneryLayer.usual(region)

  /** each a name and a hash */
  def lines: ArraySeq[(String, String)] = {
    val place = region.middle
    ArraySeq.from(CellDetail.values).flatMap(ofLayers) ++ (if (place == null) ArraySeq.empty else ofNets(place))
  }

  private def ofLayers(detail: CellDetail): ArraySeq[(String, String)] = {
    val ofCells = IntStream.range(0, cells.length).nn.parallel().nn.mapToObj[ArraySeq[String]](i => ofCell(cells(i), detail)).nn.toList.nn.asScala
    for ((layer, i) <- layers.zipWithIndex if layer.key.nonEmpty) yield s"${layer.getClass.getSimpleName}-$detail" -> DataHash.hash(ofCells.map(_(i)).mkString)
  }

  /** by layers */
  private def ofCell(cell: WorldCell, detail: CellDetail): ArraySeq[String] = {
    val plan = region.cell(cell)
    layers.map(layer => LayerHash.of(layer, plan, detail))
  }

  private def ofNets(place: GeoPoint): ArraySeq[(String, String)] = {
    val made = new TrafficNetMaker(region, DrivingSide.isLeftAt(place), TrafficCustom.at(place).boats).make(region.cells)
    ArraySeq("net-streets" -> CityMeshes.of(made.streets), "net-tracks" -> CityMeshes.of(made.tracks), "net-lines" -> CityMeshes.of(made.lines), "net-paths" -> CityMeshes.of(made.paths),
      "net-water" -> DataHash.hash(made.water.wide.map(at => s"${at.x} ${at.z} ${made.water.room(at.x, at.z)};").mkString))
  }
}


object CityMeshes {
  def of(net: TrafficNet): String = DataHash.hash(Vector[Array[?]](net.first, net.x, net.y, net.z, net.along, net.most, net.nextFirst, net.next, net.isTurn, net.stop, net.foeFirst, net.foes, net.weight, net.choice).map(_.mkString(",")).mkString(";"))
}

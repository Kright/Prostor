package me.kright.prostor.region

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.model.{CellRange, WorldCell}

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import java.util.HexFormat
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Cells out of lists, as [[Region.of]] tells. */
private[region] final class RegionMaker(name: String, toldStreets: ArraySeq[Street], buildings: ArraySeq[Building], toldAreas: ArraySeq[RegionArea], waters: ArraySeq[RegionWater], rows: ArraySeq[RegionRow], rails: ArraySeq[Rail],
                                        toldSpots: ArraySeq[RegionSpot], ground: GroundPoint => Double, own: RegionHeights | Null, middle: GeoPoint | Null) {
  BuildingChecks.check(buildings)
  for (area <- toldAreas) area.shape.requireSimple(f"a ${area.kind.toString.toLowerCase} at ${area.shape.outline(0).x}%.1f, ${area.shape.outline(0).z}%.1f")
  for (water <- waters) water.shape.requireSimple(RegionMaker.nameOf(water))
  for ((id, same) <- toldStreets.groupBy(_.id) if same.length > 1) throw new IllegalArgumentException(s"${same.length} streets have one id, $id: ${same.map(RegionMaker.nameOf).mkString(", ")}")
  for ((id, same) <- rails.groupBy(_.id) if same.length > 1) throw new IllegalArgumentException(s"${same.length} rails have one id, $id")
  for (street <- toldStreets) {
    require(street.nodes.length == street.line.points.size, s"${RegionMaker.nameOf(street)} has ${street.nodes.length} nodes for ${street.line.points.size} points: Street.of makes them")
    require(street.width > 0, s"${RegionMaker.nameOf(street)} is ${street.width} m wide")
  }

  private val joiner = new StreetJoiner(toldStreets, for (spot <- toldSpots if RegionMaker.isOnStreet(spot.kind)) yield spot.place)
  private val streets: ArraySeq[Street] = {
    val sidewalks = new SidewalkLines(for (street <- joiner.streets if street.kind == StreetKind.Sidewalk) yield street.line)
    joiner.streets.map(street => if (street.isBridge || street.isTunnel) street else street.copy(sidewalk = sidewalks.sidesWithout(street.sidewalk, street.line, street.width)))
  }
  private val spots = toldSpots.map(spot => spot.copy(id = joiner.nodeOf(spot.id)))
  private val areas = toldAreas.sortBy(area => (-area.wholeArea, area.id))

  private val cells: CellRange = {
    val rings = (buildings.map(_.shape) ++ areas.map(_.shape) ++ waters.map(_.shape)).map(_.outline) ++ (streets.map(_.line) ++ rails.map(_.line) ++ rows.map(_.line)).map(_.points) ++ spots.map(spot => FlatArray(spot.place))
    require(rings.nonEmpty, s"region '$name' has nothing in it, so nobody knows how large it is")

    var (west, north, east, south) = (Double.PositiveInfinity, Double.PositiveInfinity, Double.NegativeInfinity, Double.NegativeInfinity)
    for (ring <- rings; i <- 0 until ring.size) {
      val at = ring(i)
      require(Math.abs(at.x) < RegionMaker.farthest && Math.abs(at.z) < RegionMaker.farthest, s"region '$name' has something at ${at.x}, ${at.z}: places are metres from its middle, at most ${RegionMaker.farthest.toInt}. GeoFrame makes them of degrees")
      west = Math.min(west, at.x)
      north = Math.min(north, at.z)
      east = Math.max(east, at.x)
      south = Math.max(south, at.z)
    }
    // what ends on the border of a cell does not lie in the next one
    val (toEast, toSouth) = (Math.max(west, Math.nextDown(east)), Math.max(north, Math.nextDown(south)))
    CellRange.around(west, north, toEast, toSouth, RegionCell.side)
  }

  private val heights: RegionHeights = if (own == null) RegionHeights.bare(cells, at => told(at), waters) else {
    for (water <- waters if WaterMask.of(water.kind) != 0; inside = water.shape.toJts.getInteriorPoint.nn if own.bed(inside.getX, inside.getY) >= own.water(inside.getX, inside.getY))
      throw new IllegalArgumentException(s"${RegionMaker.nameOf(water)} has no bed in the heights of the program: RegionHeights.bare(cells, ground, waters) makes one, and so does Region.of by `ground`")
    own
  }

  private def told(at: GroundPoint): Double = {
    val height = ground(at)
    require(height.abs < 20_000, s"the ground of region '$name' is $height m high at ${at.x}, ${at.z}")

    height
  }

  private val contents: Map[WorldCell, RegionCell] = {
    val parts = cells.cells.map(cell => cell -> new RegionCellParts).toMap
    val cuts = new RegionCuts(cells)
    for (street <- streets) cuts.line(street.line.points)((cell, first, last) => parts(cell).streets += street.copy(line = RegionMaker.piece(street.line, first, last), nodes = street.nodes.slice(first, last + 1)))
    for (rail <- rails) cuts.line(rail.line.points)((cell, first, last) => parts(cell).rails += rail.copy(line = RegionMaker.piece(rail.line, first, last), nodes = rail.nodes.slice(first, last + 1)))
    for (area <- areas) cuts.shape(area.shape)((cell, shape) => parts(cell).areas += area.copy(shape = shape))
    for (water <- waters) cuts.shape(water.shape)((cell, shape) => parts(cell).waters += water.copy(shape = shape))
    for (row <- rows; cell <- cells.cells; piece <- row.line.within(cell)) parts(cell).rows += row.copy(line = piece)
    for (spot <- spots) parts.get(RegionCell.at(spot.place)).foreach(_.spots += spot)
    for (house <- buildings; cell = RegionCell.at(house.foot)) {
      require(parts.contains(cell), s"${BuildingChecks.nameOf(house)} has its foot in no cell of the region")
      parts(cell).buildings += house
    }
    for (shape <- OwnBuildings.footprintsOf(buildings)) cuts.near(shape, RegionCell.margin)(cell => parts(cell).footprints += shape)

    val frame = if (middle == null) null else new GeoFrame(middle)
    val made = for ((square, all) <- parts) yield square -> RegionCell(square, heights, BridgeDecks.none, all.buildings.to(ArraySeq), all.streets.to(ArraySeq), all.rails.to(ArraySeq), all.areas.to(ArraySeq), all.waters.to(ArraySeq),
      all.rows.to(ArraySeq), all.spots.to(ArraySeq), all.footprints.to(ArraySeq), if (frame == null) null else frame.toEarth(GroundPoint(square.middleX, square.middleZ)))
    val hasBridges = streets.exists(_.isBridge) || rails.exists(_.isBridge) || areas.exists(GroundPlan.isBridge)
    if (!hasBridges) made else {
      val decks = BridgeDecks.of(cells.cells.map(made), heights)
      made.map((square, cell) => square -> cell.copy(decks = decks))
    }
  }

  val region: Region = new RegionOfCells(s"$name $hash", cells, heights, middle)(contents)

  private def hash: String = {
    val digest = MessageDigest.getInstance("SHA-1").nn
    val lists = PlainData.text(ArraySeq(streets, buildings, areas, waters, rows, rails, spots, ArraySeq(cells), ArraySeq(String.valueOf(middle))))()
    digest.update(lists.getBytes(UTF_8))
    val step = 10.0
    val row = ByteBuffer.allocate(((cells.east - cells.west) / step).toInt * 16 + 16).nn
    for (iz <- 0 to ((cells.south - cells.north) / step).toInt) {
      row.clear()
      for (ix <- 0 to ((cells.east - cells.west) / step).toInt; (x, z) = (cells.west + ix * step, cells.north + iz * step)) row.putDouble(heights.bed(x, z)).nn.putDouble(heights.water(x, z))
      digest.update(row.flip())
    }
    HexFormat.of.nn.formatHex(digest.digest).nn.take(16)
  }
}


private object RegionMaker {
  /** metres: a cell of 64 km and more from the middle still has its places to a centimetre in a `Float` that counts from itself */
  val farthest = 200_000.0

  def nameOf(street: Street): String =
    if (street.name.nonEmpty) s"street '${street.name}'" else f"a ${street.kind.toString.toLowerCase} street from ${street.line.points(0).x}%.1f, ${street.line.points(0).z}%.1f"

  def nameOf(water: RegionWater): String = f"a ${water.kind.toString.toLowerCase} at ${water.shape.outline(0).x}%.1f, ${water.shape.outline(0).z}%.1f"

  def isOnStreet(kind: SpotKind): Boolean = kind == SpotKind.Crossing || kind == SpotKind.TrafficLight || kind == SpotKind.StopSign

  def piece(line: GroundLine, first: Int, last: Int): GroundLine =
    if (first == 0 && last == line.points.size - 1) line else new GroundLine(new FlatArray[GroundPoint](line.points.array.slice(first * 2, (last + 1) * 2), last + 1 - first))
}


private final class RegionCellParts {
  val buildings = ArrayBuffer.empty[Building]
  val streets = ArrayBuffer.empty[Street]
  val rails = ArrayBuffer.empty[Rail]
  val areas = ArrayBuffer.empty[RegionArea]
  val waters = ArrayBuffer.empty[RegionWater]
  val rows = ArrayBuffer.empty[RegionRow]
  val spots = ArrayBuffer.empty[RegionSpot]
  val footprints = ArrayBuffer.empty[GroundShape]
}

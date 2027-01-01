package me.kright.prostor.osm

import me.kright.prostor.osm.source.WholeFile
import me.kright.prostor.region.*

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*

/** Metres from the ground to the eaves that are usual in some ten kilometres around, by the houses of which the map tells: the median of each kind and size, where there are eight at least.
 *
 * @param toldShare of the houses: where it is less than [[UsualWalls.few]] a map tells of the special ones, and they say nothing of the others */
final class UsualWalls private(medians: Map[UsualWallsKey, Double], toldShare: Double) {
  /** @param custom of the land, for a kind of which too few are told */
  def apply(kind: BuildingKind, area: Double, custom: RoofCustom): Double =
    if (toldShare < UsualWalls.few) custom.walls(kind, area)
    else medians.getOrElse(UsualWallsKey(kind, UsualWalls.sizeOf(area)), medians.getOrElse(UsualWallsKey(kind, UsualWalls.anySize), custom.walls(kind, area)))

  /** against that of a house near by, which is up to 1 */
  private[osm] def weight: Double = if (toldShare < UsualWalls.few) 2 else 0.2

  private[osm] def write(file: Path): Unit =
    WholeFile.write(file)(Files.write(_, (s"$toldShare" +: medians.toVector.map((key, metres) => s"${key.kind} ${key.size} $metres").sorted).asJava))
}


object UsualWalls {
  /** goes up when what is made of a map changes */
  private[osm] val version = 3

  /** blocks of 4 km to each side that have a say in what is usual in one */
  private[osm] val reach = 2

  /** by the custom of the land alone, and by the neighbours */
  val none: UsualWalls = new UsualWalls(Map.empty, toldShare = 1)

  /** a twentieth: in the suburb of London 2 % are told, and half of them have three storeys among houses of two */
  private val few = 0.05

  private val anySize = -1

  /** @param count of all houses, told and not */
  private[osm] def of(houses: ArraySeq[ToldHouse], count: Int): UsualWalls = {
    def medians(by: ToldHouse => UsualWallsKey): Map[UsualWallsKey, Double] =
      houses.groupBy(by).collect { case (key, same) if same.length >= 8 => key -> same.map(_.walls).sorted.apply(same.length / 2) }

    new UsualWalls(medians(house => UsualWallsKey(house.kind, anySize)) ++ medians(house => UsualWallsKey(house.kind, sizeOf(house.area))), toldShare = houses.length / Math.max(count, 1).toDouble)
  }

  private[osm] def read(file: Path): UsualWalls = {
    val lines = Files.readAllLines(file).nn.asScala
    new UsualWalls(lines.tail.map(_.split(' ') match {
      case Array(kind, size, metres) => UsualWallsKey(BuildingKind.valueOf(kind), size.toInt) -> metres.toDouble
    }).toMap, toldShare = lines.head.toDouble)
  }

  /** NaN if the map does not tell */
  private[osm] def told(tags: Map[String, String], kind: BuildingKind): Double = {
    val levels = TagNumbers.metres(tags, "building:levels")
    if (levels > 0) kind.wallsOf(levels) else {
      val (height, roof) = (TagNumbers.metres(tags, "height"), TagNumbers.metres(tags, "roof:height"))
      if (roof > 0 && roof < height) height - roof else height
    }
  }

  private def sizeOf(area: Double): Int = if (area < 60) 0 else if (area < 130) 1 else if (area < 300) 2 else if (area < 900) 3 else 4
}


/** @param size a class of sizes, or -1 for all of them */
private final case class UsualWallsKey(kind: BuildingKind, size: Int)


/** @param walls metres to the eaves */
private[osm] final case class ToldHouse(at: GroundPoint, area: Double, kind: BuildingKind, walls: Double)


private[osm] object ToldHouse {
  /** null where the map tells no height */
  def of(house: MapArea): ToldHouse | Null = {
    val area = house.shape.area
    val kind = MapKinds.building(house.tags, area, house.wholeArea)
    val walls = UsualWalls.told(house.tags, kind)
    if (walls.isNaN) null else ToldHouse(house.shape.middle, area, kind, walls)
  }
}

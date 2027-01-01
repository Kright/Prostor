package me.kright.prostor.osm

import me.kright.prostor.model.{CellRange, WorldCell}
import me.kright.prostor.osm.source.*

import java.nio.channels.FileChannel
import java.nio.file.{Files, Path, StandardOpenOption}
import java.time.format.DateTimeFormatter
import java.time.{LocalDate, LocalDateTime}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.jdk.StreamConverters.*
import scala.util.Using

/** Cells of places around one middle on the disk, a file for 8 × 8 of them, and none for the open sea. Any thread may read; one cell does not wait for another. [[RegionStore.of]] finds it.
 *
 * @param cache a folder for all places; it may be not there yet
 * @param key   other data, another key; it is the name of the folder */
final class RegionStore(val place: Place, val cache: Path, val key: String) {
  val folder: Path = cache.resolve("cells").resolve(key)
  private val sources = folder.resolve("sources")
  private val index = new CellIndex(folder.resolve(s"cells.${FeatureFile.version}.index").nn)

  /** null as long as it is not cut */
  def features(cell: WorldCell): MapFeatures | Null =
    if (index.isOpenSea(cell)) new MapFeatures(ArraySeq.empty, ArraySeq.empty, ArraySeq(index.sea(cell)))
    else if (index.has(cell)) BlockFile.read(fileOf(CellBlock.of(cell)), CellBlock.of(cell), cell) else null

  def has(cell: WorldCell): Boolean = index.has(cell)

  /** It has nothing but the sea, from border to border. */
  def isOpenSea(cell: WorldCell): Boolean = index.isOpenSea(cell)

  def missing: ArraySeq[WorldCell] = place.cells.cells.filterNot(has)

  /** Of the map that the cells were cut from, the oldest if there were several; null if that was not written down. */
  def day: LocalDate | Null =
    if (Files.exists(sources)) Files.readAllLines(sources).nn.asScala.map(line => LocalDate.parse(line.take(10)).nn).minOption.orNull else null

  /** null as long as nobody has asked for the map anew */
  private[osm] def refreshedOn: LocalDate | Null = key match {
    case RegionStore.refreshed(_, day: String) => LocalDate.parse(day)
    case _ => null
  }

  /** Alone with the folder, whoever else fills it, this program or another; what they have cut meanwhile is known then. */
  private[osm] def alone(fill: => Unit): Unit = RegionStore.synchronized {
    Files.createDirectories(folder)
    Using.resource(FileChannel.open(folder.resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE).nn) { channel =>
      channel.lock()
      index.read()
      fill
    }
  }

  /** Within [[alone]], any thread, one for a block; they are there for good after [[keep]]. */
  private[osm] def write(block: CellBlock, cells: ArraySeq[(WorldCell, MapFeatures)]): Unit = {
    val onLand = cells.filterNot((cell, features) => CellIndex.isOpenSea(cell, features))
    if (onLand.nonEmpty) BlockFile.add(fileOf(block), block, onLand)
    index.add(block, cells)
  }

  private[osm] def keep(source: MapSource): Unit = {
    index.write()
    Files.writeString(sources, s"${source.day} ${source.name}\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND)
  }

  /** of what is made of all cells together
   *
   * @param kind with a version of its own before it */
  private[osm] def fileOf(cells: CellRange, kind: String): Path =
    folder.resolve(s"${cells.firstX},${cells.firstZ} ${cells.lastX},${cells.lastZ}.${FeatureFile.version}-$kind")

  private def fileOf(block: CellBlock): Path = folder.resolve(s"${block.ix} ${block.iz}.${FeatureFile.version}.block")
}


object RegionStore {
  private val refreshed = """(.*) of (\d{4}-\d\d-\d\d) [\d.]+""".r

  /** of the newest map that there is */
  def of(place: Place, cache: Path): RegionStore = new RegionStore(place, cache, keysOf(place, cache).lastOption.getOrElse(usual(place)))

  /** an empty one for a map that is fetched now */
  private[osm] def anew(place: Place, cache: Path): RegionStore =
    new RegionStore(place, cache, s"${usual(place)} of ${LocalDateTime.now.nn.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss.SSS"))}")

  /** Deletes all cells around the middle of a place but those of its newest map. */
  private[osm] def tidy(place: Place, cache: Path): Unit =
    for (key <- keysOf(place, cache).dropRight(1)) WholeFile.deleteFolder(cache.resolve("cells").resolve(key).nn)

  /** the oldest first */
  private def keysOf(place: Place, cache: Path): ArraySeq[String] = {
    val (first, folder) = (usual(place), cache.resolve("cells"))
    val all = if (Files.isDirectory(folder)) Using.resource(Files.list(folder).nn)(_.toScala(ArraySeq)).map(_.getFileName.toString) else ArraySeq.empty[String]
    all.filter {
      case `first` => true
      case refreshed(before: String, _) => before == first
      case _ => false
    }.sorted
  }

  private def usual(place: Place): String = {
    val file = place.file
    val middle = String.format(java.util.Locale.ROOT, "%.5f,%.5f", place.middle.latitudeDegrees, place.middle.longitudeDegrees).nn
    // a file that was changed is another one
    if (file == null) middle else s"$middle ${file.getFileName} ${Files.size(file)} ${Files.getLastModifiedTime(file).toMillis}"
  }
}

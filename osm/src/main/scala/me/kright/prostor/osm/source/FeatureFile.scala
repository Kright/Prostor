package me.kright.prostor.osm.source

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import java.io.{BufferedInputStream, BufferedOutputStream, DataInputStream, DataOutputStream, InputStream, OutputStream}
import java.nio.file.{Files, Path}
import java.util.zip.{Deflater, DeflaterOutputStream, InflaterInputStream}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Using

/** Features as bytes: words once, places as steps of [[Jts.steps]] from the one before, packed by zlib. */
private[osm] object FeatureFile {
  /** goes up when what is written, or what is made of a map, changes: the older files are made anew */
  val version = 7

  def write(features: MapFeatures, file: Path): Unit = WholeFile.write(file)(beside => write(features, Files.newOutputStream(beside).nn))

  def read(file: Path): MapFeatures = read(Files.newInputStream(file).nn)

  /** and closes it, as [[read]] does */
  def write(features: MapFeatures, out: OutputStream): Unit =
    Using.resource(new DeflaterOutputStream(out, new Deflater(Deflater.BEST_SPEED)))(packed => Using.resource(new DataOutputStream(new BufferedOutputStream(packed, 1 << 16)))(new FeatureWriter(_).write(features)))

  def read(in: InputStream): MapFeatures =
    Using.resource(new DataInputStream(new BufferedInputStream(new InflaterInputStream(in), 1 << 16)))(new FeatureReader(_).read())
}


private final class FeatureWriter(out: DataOutputStream) {
  private val words = mutable.LinkedHashMap.empty[String, Int]

  def write(features: MapFeatures): Unit = {
    for (tags <- features.spots.iterator.map(_.tags) ++ features.lines.iterator.map(_.tags) ++ features.areas.iterator.map(_.tags); (key, value) <- tags) {
      words.getOrElseUpdate(key, words.size)
      words.getOrElseUpdate(value, words.size)
    }
    number(words.size)
    // not `writeUTF`, which has an end at 64 KB
    for (word <- words.keysIterator) {
      val bytes = word.getBytes("UTF-8").nn
      number(bytes.length)
      out.write(bytes)
    }
    number(features.spots.length)
    for (spot <- features.spots) {
      head(spot.id, spot.tags)
      step(spot.place.x)
      step(spot.place.z)
    }
    number(features.lines.length)
    for (line <- features.lines) {
      head(line.id, line.tags)
      places(line.line.points)
      var before = 0L
      for (node <- line.nodes) {
        signed(node - before)
        before = node
      }
    }
    number(features.areas.length)
    for (area <- features.areas) {
      head(area.id, area.tags)
      out.writeDouble(area.wholeArea)
      places(area.shape.outline)
      number(area.shape.holes.length)
      area.shape.holes.foreach(places)
    }
  }

  private def head(id: OsmId, tags: Map[String, String]): Unit = {
    out.writeByte(id.kind.ordinal)
    number(id.number)
    number(tags.size)
    for ((key, value) <- tags) {
      number(words(key))
      number(words(value))
    }
  }

  private def places(points: FlatArray[GroundPoint]): Unit = {
    number(points.size)
    var before = GroundPoint(0, 0)
    for (i <- FastRange(points.size)) {
      val point = points(i)
      step(point.x - before.x)
      step(point.z - before.z)
      before = point
    }
  }

  private def step(metres: Double): Unit = signed(Math.round(metres * Jts.steps))

  private def signed(value: Long): Unit = number((value << 1) ^ (value >> 63))

  /** seven bits a byte */
  private def number(value: Long): Unit = {
    var left = value
    while ((left & ~0x7fL) != 0) {
      out.writeByte((left & 0x7f | 0x80).toInt)
      left >>>= 7
    }
    out.writeByte(left.toInt)
  }
}


private final class FeatureReader(in: DataInputStream) {
  private val words = Array.fill(number().toInt)(new String(in.readNBytes(number().toInt), "UTF-8"))

  def read(): MapFeatures = {
    val spots = ArraySeq.fill(number().toInt)(MapSpot(id(), tags = tags(), place = GroundPoint(step(), step())))
    val lines = ArraySeq.fill(number().toInt) {
      val (lineId, ofLine) = (id(), tags())
      val points = places()
      var node = 0L
      val nodes = Array.fill(points.size) {
        node += signed()
        node
      }
      MapLine(lineId, new GroundLine(points), nodes, ofLine)
    }
    val areas = ArraySeq.fill(number().toInt) {
      val (areaId, ofArea, whole) = (id(), tags(), in.readDouble())
      val outline = places()
      MapArea(areaId, new GroundShape(outline, ArraySeq.fill(number().toInt)(places())), whole, ofArea)
    }
    new MapFeatures(spots, lines, areas)
  }

  private def id(): OsmId = OsmId(OsmKind.fromOrdinal(in.readByte()), number())

  private def tags(): Map[String, String] = {
    val result = Map.newBuilder[String, String]
    for (_ <- FastRange(number().toInt)) result += words(number().toInt) -> words(number().toInt)
    result.result()
  }

  private def places(): FlatArray[GroundPoint] = {
    val points = FlatArray[GroundPoint](number().toInt)
    var place = GroundPoint(0, 0)
    for (i <- FastRange(points.size)) {
      place = GroundPoint(place.x + step(), place.z + step())
      points(i) = place
    }
    points
  }

  private def step(): Double = signed() / Jts.steps

  private def signed(): Long = {
    val value = number()
    (value >>> 1) ^ -(value & 1)
  }

  private def number(): Long = {
    var (value, shift) = (0L, 0)
    var byte = in.readUnsignedByte()
    while (byte > 0x7f) {
      value |= (byte & 0x7f).toLong << shift
      shift += 7
      byte = in.readUnsignedByte()
    }
    value | byte.toLong << shift
  }
}

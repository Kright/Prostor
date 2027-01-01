package me.kright.prostor.osm.source

import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.{Path, StandardOpenOption}
import java.time.{Instant, LocalDate, ZoneOffset}
import java.util.zip.{DataFormatException, Inflater}
import scala.collection.mutable
import scala.util.Using

/** An extract of OpenStreetMap, `.osm.pbf`: blocks of some 8000 things each, packed one by one, which any thread reads. */
private[osm] final class PbfFile(val path: Path) extends AutoCloseable {
  private val channel = FileChannel.open(path, StandardOpenOption.READ).nn
  /** where the packed content of each block begins, and its size */
  private val places = mutable.ArrayBuffer.empty[(Long, Int)]
  private var told: GeoBox | Null = null
  private var dayTold: LocalDate | Null = null

  try readHeaders() catch {
    case e: (OsmException | IndexOutOfBoundsException | IllegalArgumentException) =>
      channel.close()
      throw new OsmException(s"$path is no .osm.pbf, or only a part of one: ${e.getMessage}", e)
  }

  def blocks: Int = places.length

  /** null if it does not say what it holds */
  def box: GeoBox | Null = told

  /** of the map in it; if it does not say so that when it came here */
  def day: LocalDate = {
    val own = dayTold
    if (own != null) own else MapAnswers.dayOf(path)
  }

  def block(i: Int): PbfBlock = new PbfBlock(unpacked(places(i)(0), places(i)(1)))

  override def close(): Unit = channel.close()

  private def readHeaders(): Unit = {
    var at = 0L
    while (at < channel.size) {
      val size = ByteBuffer.wrap(bytes(at, 4)).nn.getInt
      require(size > 0 && size <= 64 * 1024, s"a header of $size bytes")
      val header = new ProtobufReader(bytes(at + 4, size), 0, size)
      var (kind, length) = ("", 0)
      while (header.next()) header.field match {
        case 1 => kind = header.string()
        case 3 => length = header.int32()
        case _ =>
      }
      val from = at + 4 + size
      require(length > 0 && from + length <= channel.size, s"a block of $length bytes at $from in a file of ${channel.size}")
      if (kind == "OSMHeader") readBox(unpacked(from, length)) else if (kind == "OSMData") places += ((from, length))
      at = from + length
    }
    require(places.nonEmpty, "it has no data")
  }

  private def readBox(content: Array[Byte]): Unit = {
    val header = new ProtobufReader(content, 0, content.length)
    while (header.next()) header.field match {
      case 1 =>
        val box = header.message()
        val sides = new Array[Double](5)
        // left, right, top, bottom, in 1e-9 degrees
        while (box.next()) if (box.field >= 1 && box.field <= 4) sides(box.field) = box.sint64() * 1e-9
        told = GeoBox.ofDegrees(south = sides(4), west = sides(1), north = sides(3), east = sides(2))
      case 4 =>
        val feature = header.string()
        if (feature != "OsmSchema-V0.6" && feature != "DenseNodes") throw new OsmException(s"it needs $feature, which is not read here")
      // seconds since 1970
      case 32 => dayTold = LocalDate.ofInstant(Instant.ofEpochSecond(header.int64()), ZoneOffset.UTC)
      case _ =>
    }
  }

  private def unpacked(from: Long, length: Int): Array[Byte] = {
    val blob = new ProtobufReader(bytes(from, length), 0, length)
    var size = 0
    var plain: Array[Byte] | Null = null
    var zipped: Array[Byte] | Null = null
    while (blob.next()) blob.field match {
      case 1 => plain = blob.content()
      case 2 => size = blob.int32()
      case 3 => zipped = blob.content()
      case 4 | 5 | 6 | 7 => throw new OsmException(s"$path is packed by another way than zlib; write it anew by `osmium cat -f pbf,pbf_compression=zlib`")
      case _ =>
    }
    val (raw, packed) = (plain, zipped)
    if (raw != null) raw
    else if (packed == null || size <= 0 || size > (64 << 20)) throw new OsmException(s"$path: a block without content")
    else {
      val content = new Array[Byte](size)
      val inflater = new Inflater()
      try {
        inflater.setInput(packed)
        var done = 0
        while (done < size && !inflater.finished) {
          val more = inflater.inflate(content, done, size - done)
          if (more == 0 && (inflater.needsInput || inflater.needsDictionary)) throw new OsmException(s"$path: a block ends too early")
          done += more
        }
        if (done < size) throw new OsmException(s"$path: a block ends too early")
      } catch {
        case e: DataFormatException => throw new OsmException(s"$path: a block is broken: ${e.getMessage}", e)
      } finally inflater.end()
      content
    }
  }

  private def bytes(from: Long, length: Int): Array[Byte] = {
    val buffer = ByteBuffer.allocate(length).nn
    while (buffer.hasRemaining) if (channel.read(buffer, from + buffer.position()) < 0) throw new OsmException(s"$path ends too early")
    buffer.array.nn
  }
}


private[osm] object PbfFile {
  def boxOf(path: Path): GeoBox = Using.resource(new PbfFile(path)) { file =>
    val box = file.box
    if (box != null) box else throw new OsmException(s"$path does not say what it holds: tell a place in it")
  }
}

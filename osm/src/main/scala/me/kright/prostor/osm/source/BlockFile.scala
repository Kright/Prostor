package me.kright.prostor.osm.source

import me.kright.prostor.model.WorldCell
import me.kright.prostor.osm.{*, given}

import java.io.{ByteArrayInputStream, ByteArrayOutputStream}
import java.nio.ByteBuffer
import java.nio.channels.{Channels, FileChannel}
import java.nio.file.{Files, Path, StandardOpenOption}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Features of the cells of a block, each packed by itself: at the beginning the size of each of the 64, 0 for one that is not there. */
private[osm] object BlockFile {
  private val count = CellBlock.side * CellBlock.side

  /** @param cells of the block; the others that the file has stay in it */
  def add(file: Path, block: CellBlock, cells: ArraySeq[(WorldCell, MapFeatures)]): Unit = {
    val packed = if (Files.exists(file)) all(file) else Array.fill(count)(Array.empty[Byte])
    for ((cell, features) <- cells) {
      val out = new ByteArrayOutputStream
      FeatureFile.write(features, out)
      packed(block.numberOf(cell)) = out.toByteArray.nn
    }
    WholeFile.write(file) { beside =>
      val bytes = ByteBuffer.allocate(4 * count + packed.map(_.length).sum).nn
      packed.foreach(one => bytes.putInt(one.length))
      packed.foreach(bytes.put(_))
      Files.write(beside, bytes.array)
    }
  }

  /** null if the file has nothing of the cell */
  def read(file: Path, block: CellBlock, cell: WorldCell): MapFeatures | Null =
    Using.resource(FileChannel.open(file, StandardOpenOption.READ).nn) { channel =>
      val (sizes, number) = (ByteBuffer.allocate(4 * count).nn, block.numberOf(cell))
      Channels.newInputStream(channel).nn.readNBytes(sizes.array, 0, 4 * count)
      val size = sizes.getInt(4 * number)
      if (size == 0) null else {
        channel.position(4L * count + (0 until number).map(i => sizes.getInt(4 * i).toLong).sum)
        FeatureFile.read(new ByteArrayInputStream(Channels.newInputStream(channel).nn.readNBytes(size)))
      }
    }

  private def all(file: Path): Array[Array[Byte]] = {
    val bytes = ByteBuffer.wrap(Files.readAllBytes(file)).nn
    for (one <- Array.fill(count)(new Array[Byte](bytes.getInt()))) yield {
      bytes.get(one)
      one
    }
  }
}

package me.kright.prostor.osm.source

import me.kright.prostor.model.WorldCell
import me.kright.prostor.region.GroundMap

import java.nio.file.Path
import java.util.zip.{Deflater, DeflaterOutputStream, InflaterInputStream}
import scala.util.Using

/** A map of the ground on the disk, some 40 kB: first with few points, for squares of 8 km and more, then with all. */
private[osm] object GroundMapFile {
  /** along the side of the first */
  val few: Int = GroundMap.most / 4

  def write(map: GroundMap, file: Path): Unit = WholeFile.writeData(file) { out =>
    for (one <- Array(map.coarser(map.along / few), map)) {
      val packed = new java.io.ByteArrayOutputStream
      Using.resource(new DeflaterOutputStream(packed, new Deflater(Deflater.BEST_SPEED)))(_.write(one.things))
      out.writeInt(packed.size)
      packed.writeTo(out)
    }
  }

  /** @param along points along the side, as [[me.kright.prostor.region.Region.groundMap]] is asked for them */
  def read(square: WorldCell, along: Int, file: Path): GroundMap = WholeFile.readData(file) { in =>
    val size = in.readInt()
    val points = if (along <= few) few else {
      in.skipNBytes(size)
      in.readInt()
      GroundMap.most
    }
    val map = new GroundMap(square, points, new InflaterInputStream(in).readNBytes(points * points).nn)
    if (points == along) map else map.coarser(points / along)
  }
}

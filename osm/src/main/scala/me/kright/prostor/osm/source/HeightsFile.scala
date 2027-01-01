package me.kright.prostor.osm.source

import me.kright.arrayview.ArrayView2dFlat
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.model.HeightMap
import me.kright.prostor.region.*

import java.io.{BufferedInputStream, BufferedOutputStream, DataInputStream, DataOutputStream}
import java.nio.file.{Files, Path}
import java.util.zip.{DeflaterOutputStream, InflaterInputStream}
import scala.util.Using

/** Heights on the disk, to a tenth of a millimetre. */
private[osm] object HeightsFile {
  def write(heights: GridHeights, file: Path): Unit =
    WholeFile.write(file) { beside =>
      Using.resource(new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(Files.newOutputStream(beside)), 1 << 16))) { out =>
        val beds = heights.beds
        for (value <- Vector(beds.x, beds.z, beds.cell, heights.waterLevel)) out.writeDouble(value)
        out.writeInt(beds.rows)
        out.writeInt(beds.columns)
        for (map <- Vector(beds, heights.waters); row <- FastRange(map.rows); column <- FastRange(map.columns)) out.writeFloat(map.heights(row, column).toFloat)
      }
    }

  def read(file: Path): GridHeights =
    Using.resource(new DataInputStream(new BufferedInputStream(new InflaterInputStream(Files.newInputStream(file)), 1 << 16))) { in =>
      val (x, z, cell, waterLevel) = (in.readDouble(), in.readDouble(), in.readDouble(), in.readDouble())
      val (rows, columns) = (in.readInt(), in.readInt())
      def map(): HeightMap = {
        val heights = ArrayView2dFlat[Double](rows, columns)
        for (row <- FastRange(rows); column <- FastRange(columns)) heights(row, column) = in.readFloat()
        new HeightMap(x, z, cell, heights)
      }
      new GridHeights(map(), map(), waterLevel)
    }
}

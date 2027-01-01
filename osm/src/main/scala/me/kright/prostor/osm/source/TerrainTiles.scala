package me.kright.prostor.osm.source

import me.kright.prostor.osm.{*, given}
import me.kright.prostor.region.*

import java.nio.file.{Files, Path}
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO

/** Heights of the Earth over the sea from the open terrain tiles, a picture a square of the world. They are of radars and lasers of many years: in a town roofs are among them. */
private[osm] final class TerrainTiles(server: MapServer, folder: Path, zoom: Int) {
  private val tiles = new ConcurrentHashMap[(Int, Int), Array[Int]]()
  private val across = 256L << zoom

  /** metres, even between the points of a picture; any thread */
  def height(place: GeoPoint): Double = {
    val u = (place.longitude / Math.PI + 1) / 2 * across - 0.5
    val v = (1 - Math.log(Math.tan(place.latitude) + 1 / Math.cos(place.latitude)) / Math.PI) / 2 * across - 0.5
    val (column, row) = (Math.floor(u).toLong, Math.floor(v).toLong)
    val (right, down) = (u - column, v - row)
    (at(column, row) * (1 - right) + at(column + 1, row) * right) * (1 - down) + (at(column, row + 1) * (1 - right) + at(column + 1, row + 1) * right) * down
  }

  /** false for the sea: the data have its floor, and 0 where they know none; a shallow one is taken for land, for that polders lie as deep */
  def isLand(place: GeoPoint): Boolean = {
    val at = height(place)
    at != 0 && at > -30
  }

  private def at(column: Long, row: Long): Double = {
    val rgb = tiles.computeIfAbsent((Math.floorMod(column >> 8, 1L << zoom).toInt, (row >> 8).toInt), key => read(key(0), key(1))).nn(((row & 255) * 256 + (column & 255)).toInt)
    ((rgb >> 16) & 255) * 256.0 + ((rgb >> 8) & 255) + (rgb & 255) / 256.0 - 32768
  }

  /** as they lie in a tile */
  private def read(column: Int, row: Int): Array[Int] = {
    val file = folder.resolve(s"$zoom/$column/$row.png")
    if (!Files.exists(file)) server.fetchTile(zoom, column, row, file)
    val picture = ImageIO.read(file.toFile)
    if (picture == null || picture.getWidth != 256 || picture.getHeight != 256) throw new OsmException(s"$file is no tile of heights; delete it")
    picture.getRGB(0, 0, 256, 256, null, 0, 256).nn
  }
}


private[osm] object TerrainTiles {
  /** of a place, the finer the smaller it is */
  def of(place: Place, cache: Path, server: MapServer): TerrainTiles = {
    val wide = Math.max(place.cells.columns, place.cells.rows)
    new TerrainTiles(server, cache.resolve("terrain"), zoom = if (wide <= 12) 14 else if (wide <= 40) 13 else if (wide <= 160) 12 else 11)
  }
}

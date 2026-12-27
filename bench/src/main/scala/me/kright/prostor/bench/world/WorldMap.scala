package me.kright.prostor.bench.world

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Where everything is: a road of 12 km through fields, a town and a wood, 2.25 km wide, far from zero. Made by a seed, without a model. */
final class WorldMap(val seed: Long) {
  private val waves = {
    val random = new Random(seed)
    ArraySeq.tabulate(8)(i => (random.between(0.002, 0.012), random.between(0.002, 0.012), random.nextDouble() * 2 * Math.PI, 5.0 / (1 + 0.4 * i)))
  }

  val tiles: ArraySeq[WorldTile] = for (row <- ArraySeq.range(0, WorldMap.rows); column <- 0 until WorldMap.columns) yield tile(column, row)

  def lampCount: Int = tiles.map(_.posts.places.size).sum

  /** the middle of the road */
  def roadX(z: Double): Double = WorldMap.middleX + 60 * Math.sin((z - WorldMap.startZ) / 700)

  /** of the ground, by a place in the world; the road and the town are nearly flat */
  def height(x: Double, z: Double): Double = {
    val hills = waves.map((u, v, phase, size) => size * Math.sin(u * x + v * z + phase)).sum
    val along = z - WorldMap.startZ
    val ofTown = WorldMap.smooth((Math.abs(along - 4500) - 1500) / 500)
    hills * WorldMap.smooth((Math.abs(x - roadX(z)) - 9) / 120) * ofTown
  }

  def tileAt(point: Pga3dPoint): WorldTile | Null = tiles.find(_.distanceTo(point) == 0).orNull

  private def tile(column: Int, row: Int): WorldTile = {
    val random = new Random(seed * 1_000_003 + row * 1009 + column)
    val side = WorldMap.side
    val (x, z) = (WorldMap.middleX + (column - WorldMap.columns / 2) * side, WorldMap.startZ + (row + 0.5) * side)
    val kind = if (row >= 12 && row < 24) TileKind.Town else if (row >= 24 && row < 42) TileKind.Wood else TileKind.Field
    val box = Pga3dAABB(Pga3dPoint(x - side / 2, -60, z - side / 2), Pga3dPoint(x + side / 2, 80, z + side / 2))

    def standing(atX: Double, atZ: Double, scale: Double): Placement =
      Placement.at(atX, height(atX, atZ), atZ, yaw = random.nextDouble() * 2 * Math.PI, scale)

    val treeCount = kind match {
      case TileKind.Field => 16
      case TileKind.Town => 24
      case TileKind.Wood => 260
    }
    // in a town they stand between the houses, which are in the middles of squares of 62.5 m
    val trees = ArraySeq.fill(treeCount) {
      if (kind == TileKind.Town) (x - side / 2 + 62.5 * random.nextInt(4) + random.between(0.0, 4.0), z + random.between(-0.5, 0.5) * side)
      else (x + random.between(-0.5, 0.5) * side, z + random.between(-0.5, 0.5) * side)
    }.filter((atX, atZ) => Math.abs(atX - roadX(atZ)) > 9)
    val stands = trees.zipWithIndex.groupMap((_, i) => (i + row + column) % WorldKit.trees.size)((at, _) => standing(at._1, at._2, random.between(0.8, 1.7)))

    val posts = if (kind == TileKind.Town) {
      for (i <- ArraySeq.range(0, 9); j <- 0 until 10) yield (x + (i - 4) * side / 9, z + (j - 4.5) * side / 10)
    } else if (column == WorldMap.columns / 2) {
      for (i <- ArraySeq.range(0, 7); aside <- Seq(-6.0, 6.0)) yield {
        val atZ = z + (i - 3) * side / 7
        (roadX(atZ) + aside, atZ)
      }
    } else ArraySeq.empty[(Double, Double)]
    new WorldTile(column, row, kind, Placement.at(x, 0, z), box,
      ArraySeq.from(stands.toSeq.sortBy(_._1).map((i, places) => new TileStands(WorldKit.trees(i), FlatArray.from(places)))),
      new TileStands(WorldKit.post, FlatArray.from(posts.map((atX, atZ) => Placement.at(atX, height(atX, atZ), atZ)))))
  }
}


object WorldMap {
  /** metres of a tile */
  inline val side = 250.0
  inline val columns = 9
  inline val rows = 48
  inline val middleX = 37_000.0
  inline val startZ = -52_000.0

  def smooth(share: Double): Double = {
    val s = Math.clamp(share, 0.0, 1.0)
    s * s * (3 - 2 * s)
  }
}

package me.kright.prostor.bench.world

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

/** The model of a tile, of which no other tile has the like: its ground, houses, rocks, and the images of their own that they have.
 *
 * @param side texels of an image of a wall; that of open ground has twice as many, that of a rock half */
final class TileModels(map: WorldMap, shared: SharedMaterials, side: Int) {
  def apply(tile: WorldTile)(using Arena): Model = {
    val random = new Random(map.seed * 7919 + tile.row * 1009 + tile.column)
    val nodes = ArrayBuffer[Node]()
    tile.kind match {
      case TileKind.Town => houses(tile, random, nodes)
      case TileKind.Wood => rocks(tile, 4, random, nodes)
      case TileKind.Field =>
        rocks(tile, 1, random, nodes)
        nodes += house(tile, random, ownWalls(random, 1), atX = 60 * (tile.column - 4).sign.max(-1) + 30, atZ = random.between(-80.0, 80.0))
    }
    val isTown = tile.kind == TileKind.Town
    val ground = SharedMaterials.painted("ground", PaintedKind.Ground, if (isTown) side else 2 * side, random, metres = if (isTown) 15.625 else 31.25,
      isGrey = isTown, hasNormals = isTown)
    val parts = ArrayBuffer(MeshPart(groundMesh(tile), ground))
    if (tile.column == WorldMap.columns / 2) parts += MeshPart(roadMesh(tile), shared.asphalt)
    new Model(Node(tile.name, Placement.id, ArraySeq.from(parts), ArraySeq.from(nodes)), ArraySeq.empty)
  }

  /** its edges are those of its neighbours; versions of two tiles may part there, so it has a skirt */
  private def groundMesh(tile: WorldTile)(using Arena): Mesh = {
    val cells = 64
    val step = WorldMap.side / cells

    // seen from above, rows go along -z
    def at(i: Int, j: Int): Pga3dPoint = place(tile, (i - cells / 2) * step, (cells / 2 - j) * step)

    val sketch = new MeshSketch("ground")
    sketch.sheet(cells, cells)(at)((i, j) => Uv(i * step, (cells - j) * step))

    def skirt(along: Int => (Int, Int)): Unit = {
      def down(k: Int, metres: Double): Pga3dPoint = {
        val (i, j) = along(k)
        val top = at(i, j)
        Pga3dPoint(top.x, top.y - metres, top.z)
      }

      for (k <- 0 until cells) sketch.quad(down(k, 2), down(k + 1, 2), down(k + 1, 0), down(k, 0), k * step)
    }

    skirt(k => (k, 0))
    skirt(k => (cells, k))
    skirt(k => (cells - k, cells))
    skirt(k => (0, cells - k))
    sketch.mesh
  }

  private def roadMesh(tile: WorldTile)(using Arena): Mesh = {
    val sketch = new MeshSketch("road")
    val rows = 64
    val step = WorldMap.side / rows

    def at(i: Int, j: Int): Pga3dPoint = {
      val z = (rows / 2 - j) * step
      val x = map.roadX(z + tile.place.pose.origin.z) - tile.place.pose.origin.x + (i - 2) * 2.0
      val ground = place(tile, x, z)
      Pga3dPoint(x, ground.y + 0.06, z)
    }

    sketch.sheet(columns = 4, rows)(at)((i, j) => Uv(i * 2.0, (rows - j) * step))
    sketch.mesh
  }

  private def houses(tile: WorldTile, random: Random, nodes: ArrayBuffer[Node])(using Arena): Unit = {
    val walls = ownWalls(random, 4) ++ ArraySeq.fill(4)(shared.walls(random.nextInt(shared.walls.size)))
    val square = WorldMap.side / 4
    for (i <- 0 until 4; j <- 0 until 4) {
      val (x, z) = ((i - 1.5) * square, (j - 1.5) * square)
      val toRoad = Math.abs(x + tile.place.pose.origin.x - map.roadX(z + tile.place.pose.origin.z))
      if (toRoad > 20) nodes += house(tile, random, walls, x, z)
    }
  }

  private def house(tile: WorldTile, random: Random, walls: ArraySeq[Material], atX: Double, atZ: Double)(using Arena): Node = {
    val sketch = new HouseSketch(random)
    Node("house", stand(tile, atX, atZ, yaw = Math.PI / 2 * random.nextInt(4)), ArraySeq(
      MeshPart(sketch.walls.mesh, walls(random.nextInt(walls.size))),
      MeshPart(sketch.panes.mesh, shared.pane),
      MeshPart(sketch.trim.mesh, shared.trim),
      MeshPart(sketch.roof.mesh, shared.roofs(random.nextInt(shared.roofs.size)))), ArraySeq.empty)
  }

  private def ownWalls(random: Random, count: Int)(using Arena): ArraySeq[Material] = ArraySeq.tabulate(count) { i =>
    SharedMaterials.painted(s"own wall $i", if (random.nextBoolean()) PaintedKind.Bricks else PaintedKind.Plaster, side, random, metres = 4)
  }

  private def rocks(tile: WorldTile, count: Int, random: Random, nodes: ArrayBuffer[Node])(using Arena): Unit = for (i <- 0 until count) {
    val material = SharedMaterials.painted(s"rock $i", PaintedKind.Rock, side / 2, random, metres = 3)
    val x = random.between(15.0, 0.45 * WorldMap.side) * (if (random.nextBoolean()) 1 else -1)
    val isOnRoad = Math.abs(x + tile.place.pose.origin.x - map.roadX(tile.place.pose.origin.z)) < 40
    nodes += Node(s"rock $i", stand(tile, if (isOnRoad) -100 * x.sign else x, random.between(-0.45, 0.45) * WorldMap.side, random.nextDouble() * 6),
      ArraySeq(MeshPart(rockMesh(random), material)), ArraySeq.empty)
  }

  private def rockMesh(random: Random)(using Arena): Mesh = {
    val (around, up) = (112, 56)
    val radius = random.between(1.5, 5.0)
    val bumps = ArraySeq.tabulate(24) { i =>
      val size = 1.5 + i * 0.6
      (random.nextGaussian() * size, random.nextGaussian() * size, random.nextGaussian() * size, random.nextDouble() * 2 * Math.PI, 0.32 / size)
    }

    def at(i: Int, j: Int): Pga3dPoint = {
      val turn = 2 * Math.PI * i / around
      val lift = Math.PI * (Math.clamp(j, 0, up).toDouble / up - 0.5)
      val (x, y, z) = (Math.cos(lift) * Math.sin(turn), Math.sin(lift), Math.cos(lift) * Math.cos(turn))
      val size = radius * (1 + bumps.map((u, v, w, phase, height) => height * Math.sin(u * x + v * y + w * z + phase)).sum)
      Pga3dPoint(x * size, y * size * 0.7, z * size)
    }

    val sketch = new MeshSketch("rock")
    sketch.sheet(around, up)(at)((i, j) => Uv(2 * Math.PI * radius * i / around, Math.PI * radius * (1 - j.toDouble / up)))
    sketch.mesh
  }

  /** @param x of the tile, as `z` */
  private def place(tile: WorldTile, x: Double, z: Double): Pga3dPoint = {
    val zero = tile.place.pose.origin
    Pga3dPoint(x, map.height(zero.x + x, zero.z + z), z)
  }

  private def stand(tile: WorldTile, x: Double, z: Double, yaw: Double): Placement = Placement.at(x, place(tile, x, z).y, z, yaw)
}

package me.kright.prostor.examples

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** Hills that are a function of the place, and squares of them of any size: each has as many triangles as any other.
 *
 * @param hasForms a colour for each size, in place of grass, rock and snow */
final class HillLand(hasForms: Boolean) {
  def height(x: Double, z: Double): Double = {
    var (sum, length, most) = (0.0, 24_000.0, 900.0)
    for (i <- FastRange(9)) {
      val turn = i * 2.4
      val (along, across) = ((x * Math.cos(turn) + z * Math.sin(turn)) / length, (z * Math.cos(turn) - x * Math.sin(turn)) / length)
      // a sharp edge above and a round valley below
      sum += most * (1 - Math.abs(Math.sin(along * Math.PI + i)) - 0.5 * Math.abs(Math.sin(across * Math.PI * 0.8 + 2 * i)))
      length *= 0.47
      most *= 0.45
    }
    sum
  }

  def box(cell: WorldCell): Pga3dAABB = {
    val heights = for (i <- 0 to 8; k <- 0 to 8) yield height(cell.west + i * cell.side / 8, cell.north + k * cell.side / 8)
    val spare = Math.min(cell.side / 4, 500)
    Pga3dAABB(Pga3dPoint(cell.west, heights.min - spare, cell.north), Pga3dPoint(cell.east, heights.max + spare, cell.south))
  }

  /** from the middle of the square, at height 0. Its border goes straight down, so nobody sees through where a square twice as wide begins. */
  def model(cell: WorldCell)(using Arena): Model = {
    val (step, side) = (cell.side / HillLand.steps, HillLand.steps + 3)
    val (places, normals) = (FlatArray[Pga3dPoint](side * side), FlatArray[Pga3dVector](side * side))
    for (row <- FastRange(side); column <- FastRange(side)) {
      val i = row * side + column
      val (toRow, toColumn) = (Math.clamp(row - 1, 0, HillLand.steps), Math.clamp(column - 1, 0, HillLand.steps))
      val (x, z) = (cell.west + toColumn * step, cell.north + toRow * step)
      val y = height(x, z)
      normals(i) = Pga3dVector(height(x - step, z) - height(x + step, z), 2 * step, height(x, z - step) - height(x, z + step)).normalizedByNorm
      places(i) = Pga3dPoint(x - cell.middleX, if (toRow == row - 1 && toColumn == column - 1) y else y - 2 * step, z - cell.middleZ)
    }
    val triangles = Array.tabulate((side - 1) * (side - 1)) { i =>
      val corner = i / (side - 1) * side + i % (side - 1)
      Array(corner, corner + side, corner + side + 1, corner, corner + side + 1, corner + 1)
    }.flatten
    val mesh = Mesh("hills", places, triangles, normals = normals).colored((place, normal) => if (hasForms) HillLand.colorOf(cell.side) else HillLand.cover(place.y, normal.y))
    // a wider square is what is seen of it from afar: no time goes into coarser versions of this one
    Model(Node("hills", parts = ArraySeq(MeshPart(mesh, HillLand.ground, limits = LodLimits(most = 1)))))
  }
}


private object HillLand {
  /** along a side of a square */
  private inline val steps = 48
  private val ground = Material("ground", roughness = 0.95)
  private val (grass, rock, snow) = (LinearColor(0.07, 0.1, 0.03), LinearColor(0.16, 0.14, 0.12), LinearColor(0.75, 0.78, 0.82))

  private def cover(height: Double, steepness: Double): LinearColor = if (steepness < 0.92) rock else if (height > 700) snow else grass

  private def colorOf(side: Double): LinearColor = {
    val hue = Math.log(side / 500) / Math.log(2) * 2.6
    LinearColor(0.2 + 0.17 * Math.cos(hue), 0.2 + 0.17 * Math.cos(hue - 2.1), 0.2 + 0.17 * Math.cos(hue + 2.1))
  }
}

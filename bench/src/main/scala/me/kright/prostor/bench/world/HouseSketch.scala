package me.kright.prostor.bench.world

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

import scala.util.Random

/** A house of its own measures around zero: walls with windows set into them, panes with bars, a roof. Some 40 triangles a window. */
final class HouseSketch(random: Random) {
  private val cellsX = random.between(4, 8)
  private val cellsZ = random.between(3, 5)
  private val floors = random.between(2, 6)
  private val cell = random.between(2.6, 3.2)
  private val floor = random.between(2.8, 3.4)
  private val depth = random.between(0.1, 0.3)
  private val windowWidth = random.between(0.9, 1.5)
  private val windowHeight = random.between(1.2, 1.7)
  private val halfX = cellsX * cell / 2
  private val halfZ = cellsZ * cell / 2
  private val top = floors * floor + 0.4
  private val up = Pga3dVector(0, 1, 0)

  val walls = new MeshSketch("walls")
  val panes = new MeshSketch("panes")
  val trim = new MeshSketch("trim")
  val roof = new MeshSketch("roof")

  wall(Pga3dPoint(-halfX, 0, halfZ), right = Pga3dVector(1, 0, 0), out = Pga3dVector(0, 0, 1), cellsX)
  wall(Pga3dPoint(halfX, 0, halfZ), right = Pga3dVector(0, 0, -1), out = Pga3dVector(1, 0, 0), cellsZ)
  wall(Pga3dPoint(halfX, 0, -halfZ), right = Pga3dVector(-1, 0, 0), out = Pga3dVector(0, 0, -1), cellsX)
  wall(Pga3dPoint(-halfX, 0, -halfZ), right = Pga3dVector(0, 0, 1), out = Pga3dVector(-1, 0, 0), cellsZ)
  gable()

  private def wall(corner: Pga3dPoint, right: Pga3dVector, out: Pga3dVector, cells: Int): Unit = {
    def at(u: Double, v: Double, inside: Double): Pga3dPoint = corner + right * u + up * v - out * inside

    /** its left, bottom, right and top edges */
    def flat(into: MeshSketch, u: Double, v: Double, toU: Double, toV: Double, inside: Double): Unit =
      into.quad(at(u, v, inside), at(toU, v, inside), at(toU, toV, inside), at(u, toV, inside), u, top - toV)

    flat(walls, 0, -3, cells * cell, 0.4, 0)
    for (i <- 0 until cells; j <- 0 until floors) {
      val (u, v) = (i * cell, 0.4 + j * floor)
      val (left, bottom) = (u + (cell - windowWidth) / 2, v + 0.9)
      val (end, over) = (left + windowWidth, bottom + windowHeight)
      flat(walls, u, v, u + cell, bottom, 0)
      flat(walls, u, over, u + cell, v + floor, 0)
      flat(walls, u, bottom, left, over, 0)
      flat(walls, end, bottom, u + cell, over, 0)
      trim.quad(at(left, bottom, 0), at(end, bottom, 0), at(end, bottom, depth), at(left, bottom, depth))
      trim.quad(at(left, over, depth), at(end, over, depth), at(end, over, 0), at(left, over, 0))
      trim.quad(at(left, bottom, 0), at(left, bottom, depth), at(left, over, depth), at(left, over, 0))
      trim.quad(at(end, bottom, depth), at(end, bottom, 0), at(end, over, 0), at(end, over, depth))
      flat(panes, left, bottom, end, over, depth)
      bar(at, left + windowWidth / 2 - 0.03, bottom, left + windowWidth / 2 + 0.03, over)
      bar(at, left, bottom + windowHeight * 0.62, end, bottom + windowHeight * 0.62 + 0.06)
      bar(at, left - 0.08, bottom - 0.08, end + 0.08, bottom, from = 0.0, to = -0.1)
    }
  }

  private def bar(at: (Double, Double, Double) => Pga3dPoint, u: Double, v: Double, toU: Double, toV: Double, from: Double = depth, to: Double = depth - 0.05): Unit = {
    trim.quad(at(u, v, to), at(toU, v, to), at(toU, toV, to), at(u, toV, to))
    trim.quad(at(u, toV, to), at(toU, toV, to), at(toU, toV, from), at(u, toV, from))
    trim.quad(at(u, v, from), at(toU, v, from), at(toU, v, to), at(u, v, to))
  }

  private def gable(): Unit = {
    val rise = halfZ * random.between(0.5, 1.0)
    val (x, z) = (halfX + 0.4, halfZ + 0.4)
    val low = top - 0.4 * rise / halfZ
    val (left, right) = (Pga3dPoint(-x, top + rise, 0), Pga3dPoint(x, top + rise, 0))
    roof.quad(Pga3dPoint(-x, low, z), Pga3dPoint(x, low, z), right, left)
    roof.quad(Pga3dPoint(x, low, -z), Pga3dPoint(-x, low, -z), left, right)
    // from beneath
    trim.quad(Pga3dPoint(x, low, z), Pga3dPoint(-x, low, z), left, right)
    trim.quad(Pga3dPoint(-x, low, -z), Pga3dPoint(x, low, -z), right, left)
    walls.quad(Pga3dPoint(halfX, top, halfZ), Pga3dPoint(halfX, top, -halfZ), Pga3dPoint(halfX, top + rise, 0), Pga3dPoint(halfX, top + rise, 0))
    walls.quad(Pga3dPoint(-halfX, top, -halfZ), Pga3dPoint(-halfX, top, halfZ), Pga3dPoint(-halfX, top + rise, 0), Pga3dPoint(-halfX, top + rise, 0))
  }
}

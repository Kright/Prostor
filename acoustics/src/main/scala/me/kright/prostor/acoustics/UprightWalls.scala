package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.Placement

import scala.collection.mutable.ArrayBuffer

/** The triangles of a mesh that stand upright, found by where they are; made with the mesh, read from any thread. */
private[acoustics] final class UprightWalls(mesh: AcousticMesh, place: Placement) {
  /** for each triangle what [[WallTriangle]] tells */
  val numbers: Array[Double] = {
    val found = new ArrayBuffer[Double]
    for (part <- mesh.parts) {
      val material = part.material
      val passing = material.transmission
      part.triangles.foreach { triangle =>
        val (a, b, c) = (place(triangle.a), place(triangle.b), place(triangle.c))
        val across = Pga3dVector.crossRightHanded(b - a, c - a)
        if (across.norm > UprightWalls.smallest && Math.abs(across.y) < UprightWalls.upright * across.norm) {
          val normal = across.normalizedByNorm
          for (corner <- Seq(a, b, c)) found ++= Seq(corner.x, corner.y, corner.z)
          found ++= Seq(normal.x, normal.y, normal.z, normal.x * a.x + normal.y * a.y + normal.z * a.z)
          for (taken <- Seq(material.absorption.low, material.absorption.middle, material.absorption.high)) found += Math.sqrt((1 - taken) * (1 - material.scattering))
          for (through <- Seq(passing.low, passing.middle, passing.high)) found += through * through
        }
      }
    }
    found.toArray
  }

  def size: Int = numbers.length / WallTriangle.size

  /** the first cell of each along x and along z, and the last ones */
  private val fromX, fromZ, toX, toZ = new Array[Int](size)
  /** those that are in too many cells: they are always asked */
  private val large = new ArrayBuffer[Int]

  /** cells that have any, in order, and where what each has begins in `items` */
  private val (cells, starts, items) = {
    val pairs = new ArrayBuffer[(cell: Long, item: Int)]
    for (i <- 0 until size) {
      val at = i * WallTriangle.size
      fromX(i) = cell(least(at))
      toX(i) = cell(most(at))
      fromZ(i) = cell(least(at + 2))
      toZ(i) = cell(most(at + 2))
      if ((toX(i) - fromX(i) + 1L) * (toZ(i) - fromZ(i) + 1L) > UprightWalls.mostCells) large += i
      else for (x <- fromX(i) to toX(i); z <- fromZ(i) to toZ(i)) pairs += ((cell = key(x, z), item = i))
    }
    val sorted = pairs.sortBy(_.cell)
    val firsts = sorted.indices.filter(i => i == 0 || sorted(i).cell != sorted(i - 1).cell)
    (firsts.map(sorted(_).cell).toArray, (firsts :+ sorted.size).toArray, sorted.map(_.item).toArray)
  }

  /** where each begins in `numbers` that may be within a square around a place in plan, once */
  def around(x: Double, z: Double, reach: Double)(visit: Int => Unit): Unit = {
    large.foreach(i => visit(i * WallTriangle.size))
    val (firstX, firstZ) = (cell(x - reach), cell(z - reach))
    for (cellX <- firstX to cell(x + reach); cellZ <- firstZ to cell(z + reach)) {
      val found = java.util.Arrays.binarySearch(cells, key(cellX, cellZ))
      if (found >= 0) for (k <- starts(found) until starts(found + 1)) {
        val i = items(k)
        if (Math.max(fromX(i), firstX) == cellX && Math.max(fromZ(i), firstZ) == cellZ) visit(i * WallTriangle.size)
      }
    }
  }

  private def least(at: Int): Double = Math.min(numbers(at), Math.min(numbers(at + 3), numbers(at + 6)))

  private def most(at: Int): Double = Math.max(numbers(at), Math.max(numbers(at + 3), numbers(at + 6)))

  private def cell(metres: Double): Int = Math.floor(metres / UprightWalls.cellSize).toInt

  private def key(x: Int, z: Int): Long = x.toLong << 32 | (z & 0xffffffffL)
}


private[acoustics] object UprightWalls {
  /** of a normal, along y: 30° off upright. The library leaves out the images of the same walls. */
  inline val upright = 0.5
  /** m², twice */
  private inline val smallest = 1e-6
  /** metres */
  private inline val cellSize = 16.0
  private inline val mostCells = 1024
}


/** Where the numbers of a triangle lie, one after another: its corners, the plane `normal · point = distance`, and for each band what it mirrors of the pressure and what comes through it twice.
 * [[MirrorFinder]] adds the number of its plane. */
private[acoustics] object WallTriangle {
  inline val normal = 9
  inline val distance = 12
  inline val mirrored = 13
  inline val through = 16
  inline val size = 19
}

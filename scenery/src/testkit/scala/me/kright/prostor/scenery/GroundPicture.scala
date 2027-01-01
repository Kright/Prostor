package me.kright.prostor.scenery

import me.kright.prostor.loading.PartModel
import me.kright.prostor.model.{MeshPart, WorldCell}
import me.kright.prostor.region.{Region, RegionGround, RegionPoint}

import java.lang.foreign.Arena
import scala.collection.mutable.ArrayBuffer
import scala.util.{Random, Using}

/** What [[GroundLayer]] draws of a cell from near, asked by going over all of its triangles: against it [[RegionGround]] is proved. */
final class GroundPicture(region: Region, square: WorldCell) {
  /** x, y, z of three corners each, metres in the region: those that are seen from above */
  val triangles: Array[Double] = Using.resource(Arena.ofShared.nn) { memory =>
    val found = ArrayBuffer[Double]()
    for (thing <- new GroundLayer(region).things(region.cell(square), CellDetail.Near); model = thing.asInstanceOf[PartModel].make(using memory); part <- model.root.parts if GroundPicture.carrying(part.material.name))
      addTo(found, part)
    found.toArray
  }

  private def addTo(found: ArrayBuffer[Double], part: MeshPart): Unit =
    part.mesh.triangles(lod = 0).foreach { triangle =>
      val (a, b, c) = (triangle.a, triangle.b, triangle.c)
      if ((b.z - a.z) * (c.x - a.x) - (b.x - a.x) * (c.z - a.z) > 1e-9) for (corner <- Array(a, b, c)) found += corner.x + square.middleX += corner.y += corner.z + square.middleZ
    }

  /** heights at a place, from below */
  def heightsAt(x: Double, z: Double): Array[Double] = {
    val found = ArrayBuffer[Double]()
    for (i <- 0 until triangles.length by 9) {
      val (ax, az) = (triangles(i), triangles(i + 2))
      val (bx, bz, cx, cz) = (triangles(i + 3) - ax, triangles(i + 5) - az, triangles(i + 6) - ax, triangles(i + 8) - az)
      val area = bx * cz - cx * bz
      val (ofB, ofC) = (((x - ax) * cz - cx * (z - az)) / area, (bx * (z - az) - (x - ax) * bz) / area)
      if (ofB >= -1e-6 && ofC >= -1e-6 && ofB + ofC <= 1 + 1e-6) found += triangles(i + 1) + ofB * (triangles(i + 4) - triangles(i + 1)) + ofC * (triangles(i + 7) - triangles(i + 1))
    }
    found.sorted.toArray
  }
}


object GroundPicture {
  private val carrying = Set("city ground", "city water")

  /** Asks both of many places of a cell, a third of them anywhere, a third within a step of an edge, a third at the border. Returns what differs.
   *
   * @return how many places are on bridges and how many under them, and what is wrong */
  def compare(ground: RegionGround, square: WorldCell, places: Int): (onBridge: Int, underBridge: Int, wrong: Vector[String]) = {
    val picture = new GroundPicture(ground.region, square)
    val random = new Random(square.ix * 31 + square.iz)
    val told = new RegionPoint
    var (onBridge, underBridge) = (0, 0)
    val wrong = Vector.newBuilder[String]
    for (i <- 0 until places) {
      def anywhere(from: Double): Double = from + random.nextDouble() * square.side
      val (x, z) = i % 3 match {
        case 0 => (anywhere(square.west), anywhere(square.north))
        case 1 =>
          val corner = 3 * random.nextInt(picture.triangles.length / 3)
          (picture.triangles(corner) + random.nextGaussian() * 0.15, picture.triangles(corner + 2) + random.nextGaussian() * 0.15)
        case _ =>
          val within = 0.002 * random.nextDouble()
          if (random.nextBoolean()) (if (random.nextBoolean()) square.west + within else square.east - within, anywhere(square.north)) else (anywhere(square.west), if (random.nextBoolean()) square.north + within else square.south - within)
      }
      if (square.contains(x, z)) {
        val heights = picture.heightsAt(x, z)
        // on each floor, and between them
        for (y <- heights.map(_ + 0.2) :+ 10_000.0) {
          ground.floorAt(x, y, z, told)
          val drawn = told.height + told.water
          def isSleeper(height: Double): Boolean = Math.abs(height - drawn - 0.03) < 1e-3
          val top = heights.filter(height => height <= y + 0.5 && !isSleeper(height))
          val isRail = top.nonEmpty && told.isBridge && top.last - drawn < 1.5 && ground.walls(x, z, 0.8).nonEmpty
          if (told.isBridge) onBridge += 1 else if (heights.exists(_ > drawn + 2)) underBridge += 1
          if (!heights.exists(height => Math.abs(height - drawn) < 2e-3)) wrong += f"$x%.3f $z%.3f from $y%.2f: told $drawn%.3f ${told.kind}, drawn ${heights.map(h => f"$h%.3f").mkString(" ")}"
          else if (top.nonEmpty && top.last - drawn > 2e-3 && !isRail) wrong += f"$x%.3f $z%.3f from $y%.2f: told $drawn%.3f ${told.kind} and not the highest of ${heights.map(h => f"$h%.3f").mkString(" ")}"
          if (Math.abs(ground.floor(x, y, z) - told.height) > 0) wrong += f"$x%.3f $z%.3f: floor and floorAt differ"
        }
      }
    }
    (onBridge, underBridge, wrong.result())
  }
}

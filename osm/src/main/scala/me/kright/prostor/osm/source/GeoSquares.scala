package me.kright.prostor.osm.source

import me.kright.prostor.region.*

import scala.collection.immutable.ArraySeq

/** Squares of one grid on the Earth, for all places: what is asked of a map are whole ones, so that places beside each other share them. Half a kilometre to the north, and to the east about as much where most people live. */
private[osm] object GeoSquares {
  private val (rowsInDegree, columnsInDegree) = (200, 100)
  /** metres that a place of 4 km is wide with all that is told around it */
  private val inOneQuestion = 4600.0
  /** radians, some millimetres: what is narrower is not there */
  private val sliver = 1e-9

  /** what is left of the boxes without another one */
  def without(boxes: ArraySeq[GeoBox], taken: GeoBox): ArraySeq[GeoBox] = boxes.flatMap { box =>
    val (south, west, north, east) = (Math.max(box.south, taken.south), Math.max(box.west, taken.west), Math.min(box.north, taken.north), Math.min(box.east, taken.east))
    if (north - south < sliver || east - west < sliver) ArraySeq(box)
    else for ((s, w, n, e) <- ArraySeq((box.south, box.west, south, box.east), (north, box.west, box.north, box.east), (south, box.west, north, west), (south, east, north, box.east)) if n - s > sliver && e - w > sliver) yield GeoBox(s, w, n, e)
  }

  /** Boxes of whole squares, few of them, each small enough for one question: together they have all of the box that is not known yet. */
  def missing(box: GeoBox, known: ArraySeq[GeoBox]): ArraySeq[GeoBox] = {
    def first(radians: Double, inDegree: Int): Int = Math.floor(Math.toDegrees(radians) * inDegree + 1e-6).toInt

    def last(radians: Double, inDegree: Int): Int = Math.ceil(Math.toDegrees(radians) * inDegree - 1e-6).toInt - 1

    val (firstRow, firstColumn) = (first(box.south, rowsInDegree), first(box.west, columnsInDegree))
    val (rows, columns) = (last(box.north, rowsInDegree) - firstRow + 1, last(box.east, columnsInDegree) - firstColumn + 1)

    def boxOf(row: Int, column: Int, high: Int, wide: Int): GeoBox =
      GeoBox.ofDegrees(south = (firstRow + row) / rowsInDegree.toDouble, west = (firstColumn + column) / columnsInDegree.toDouble, north = (firstRow + row + high) / rowsInDegree.toDouble, east = (firstColumn + column + wide) / columnsInDegree.toDouble)

    val unknown = known.foldLeft(ArraySeq(box))(without)
    val isMissing = Array.tabulate(rows, columns)((row, column) => without(unknown, boxOf(row, column, 1, 1)) != unknown)
    val height = Math.toRadians(1.0 / rowsInDegree) * GeoBox.earthRadius
    val width = Math.toRadians(1.0 / columnsInDegree) * GeoBox.earthRadius * Math.cos(box.middle.latitude)
    val found = ArraySeq.newBuilder[GeoBox]
    for (row <- 0 until rows; column <- 0 until columns if isMissing(row)(column)) {
      val wide = inOne(isMissing(row).segmentLength(identity, column), width)
      val high = inOne(isMissing.segmentLength(_.slice(column, column + wide).forall(identity), row), height)
      for (r <- row until row + high; c <- column until column + wide) isMissing(r)(c) = false
      found += boxOf(row, column, high, wide)
    }
    found.result()
  }

  /** of so many squares of so many metres those for one question; the others are asked for by questions as large */
  private def inOne(count: Int, metres: Double): Int = {
    // it begins and ends within a square
    val most = Math.floor(inOneQuestion / metres).toInt + 2
    Math.ceil(count / Math.ceil(count / most.toDouble)).toInt
  }
}

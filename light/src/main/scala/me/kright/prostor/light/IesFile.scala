package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dVector

/** Candela of a lamp as measured, by IES LM-63 of 1986 to 2019, type C: the axis is straight down in the room of the maker, which is +z of the
 * lamp here; the plane of 0 degrees is towards its +x, that of 90 towards -y, for they are counted against the clock as seen from above.
 *
 * @param verticals degrees from the axis, growing
 * @param horizontals degrees around it, growing; what the file leaves out is symmetrical
 * @param values candela of all verticals, for one horizontal after another */
final class IesFile private(verticals: Array[Double], horizontals: Array[Double], values: Array[Double]) {
  /** @param direction a unit vector in the axes of the lamp */
  def candela(direction: Pga3dVector): Double = {
    val vertical = Math.toDegrees(Math.atan2(Math.hypot(direction.x, direction.y), direction.z))
    // files round their last angle
    if (vertical < verticals.head - 1e-3 || vertical > verticals.last + 1e-3) return 0

    val (row, down) = placeAmong(verticals, vertical)
    val (column, around) = placeAmong(horizontals, measuredFor(Math.toDegrees(Math.atan2(-direction.y, direction.x))))

    def at(dRow: Int, dColumn: Int): Double = {
      values(Math.min(column + dColumn, horizontals.length - 1) * verticals.length + Math.min(row + dRow, verticals.length - 1))
    }

    (at(0, 0) * (1 - down) + at(1, 0) * down) * (1 - around) + (at(0, 1) * (1 - down) + at(1, 1) * down) * around
  }

  /** the angle that stands for this one by the symmetry of the file */
  private def measuredFor(horizontal: Double): Double = {
    val angle = (horizontal + 360) % 360
    val (first, last) = (horizontals.head, horizontals.last)
    if (last == first) first
    else if (last - first > 180) angle
    else if (first == 90) (if (angle < 90) 180 - angle else if (angle > 270) 540 - angle else angle)
    else {
      val half = if (angle > 180) 360 - angle else angle
      if (last <= 90 && half > 90) 180 - half else half
    }
  }

  /** the last of `angles` that is not greater, and how far `angle` is on the way to the next one */
  private def placeAmong(angles: Array[Double], angle: Double): (Int, Double) = {
    val found = Math.max(angles.lastIndexWhere(_ <= angle), 0)
    if (found == angles.length - 1) (found, 0.0)
    else (found, Math.clamp((angle - angles(found)) / (angles(found + 1) - angles(found)), 0, 1))
  }
}


object IesFile {
  /** @param name for errors */
  def read(text: String, name: String): IesFile = {
    val tilt = """(?m)^\s*TILT\s*=\s*(\S+).*$""".r.findFirstMatchIn(text)
      .getOrElse(throw new IllegalArgumentException(s"$name is no IES file: it has no line of TILT"))
    val numbers = text.substring(tilt.end).nn.trim.nn.split("[\\s,]+").iterator

    def next(what: String): Double = {
      val word = if (numbers.hasNext) numbers.next() else "nothing"
      word.toDoubleOption.getOrElse(throw new IllegalArgumentException(s"$name: $word where $what should be"))
    }

    def many(count: Double, what: String): Array[Double] = {
      if (!(count >= 1 && count <= 100_000)) throw new IllegalArgumentException(s"$name: there are $count of $what")
      Array.fill(count.toInt)(next(what))
    }

    if (tilt.group(1).nn == "INCLUDE") {
      next("the position of the tilted lamp")
      many(2 * next("the number of tilts"), "the tilts")
    }
    many(2, "the number of lamps and their lumens")
    val multiplier = next("the multiplier of candela")
    val counts = many(2, "the numbers of angles")
    val kind = next("the type of photometry")
    if (kind != 1) throw new IllegalArgumentException(s"$name: photometry of type ${if (kind == 2) "B" else "A"} is not read, only that of type C")
    many(4, "the units and the size of the lamp")
    val ballast = next("the factor of the ballast")
    val ofLamp = next("the factor of the ballast with its lamp")
    // since 2019 this number says how the file was made
    val factor = if (text.startsWith("IES:LM-63-2019")) ballast else ballast * ofLamp
    next("the watts")
    val verticals = many(counts(0), "the vertical angles")
    val horizontals = many(counts(1), "the horizontal angles")
    for ((angles, what) <- Seq((verticals, "vertical"), (horizontals, "horizontal")); i <- 1 until angles.length if !(angles(i) > angles(i - 1))) {
      throw new IllegalArgumentException(s"$name: the $what angles do not grow: ${angles(i)} after ${angles(i - 1)}")
    }
    val values = many(counts(0) * counts(1), "the candela").map(_ * multiplier * factor)
    new IesFile(verticals, horizontals, values)
  }
}

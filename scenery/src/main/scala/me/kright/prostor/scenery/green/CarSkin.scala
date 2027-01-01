package me.kright.prostor.scenery.green

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.LinearColor

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** The body of a car without a hole: across at each of its sections lie [[CarSkin.rows]] + 1 points from the sill to the middle of the roof, and between two sections all of them are joined.
 *
 * Rows from below: sill, side, side under the windows, windows, the rail over them, two of the roof. Before the windows the last four lie flat, on the bonnet, so of them the glass of the windscreen and its posts come by themselves. */
private final class CarSkin(car: CarShape, version: Int, shape: ThingShape) {
  import CarSkin.*
  import ThingFinish.*

  val finish: ThingFinish = if (car.paint == null) CarPaint else Gloss
  val color: LinearColor = if (car.paint == null) LinearColor.white else car.paint
  private val stations = car.stations
  private val outlines: ArraySeq[Array[Pga3dPoint]] = stations.map(outlineOf)
  private val archRadius = car.wheelRadius + 0.065
  private val arches: ArraySeq[Double] = if (version > 0) ArraySeq.empty else car.axles.filter(z => z - archRadius > stations.head.z && z + archRadius < stations.last.z)
  /** metres that the ends are rounded by */
  private val rounded = if (version == 0) 0.05 else 0.0

  def rearEnd: Double = stations.head.z - rounded

  def frontEnd: Double = stations.last.z + rounded

  /** the points of a station, on the side of positive x */
  private def outlineOf(at: CarStation): Array[Pga3dPoint] = {
    val belt = at.bottom + 0.62 * (at.shoulder - at.bottom)
    val lower = Array(Pga3dPoint(at.half - 0.06, at.bottom, at.z), Pga3dPoint(at.half, at.bottom + 0.22 * (at.shoulder - at.bottom), at.z), Pga3dPoint(at.half + 0.02, belt, at.z), Pga3dPoint(at.half - 0.03, at.shoulder, at.z))
    val foot = lower.last
    val upper = if (at.hasCabin) {
      val eaves = Pga3dPoint(at.halfRoof, at.roof - 0.05, at.z)
      Array(foot + (eaves - foot) * 0.9, eaves, Pga3dPoint(at.halfRoof * 0.78, at.roof, at.z), Pga3dPoint(0, at.roof + 0.025, at.z))
    } else Array(Pga3dPoint(at.half - 0.055, at.shoulder + 0.008, at.z), Pga3dPoint(at.half - 0.13, at.shoulder + 0.02, at.z), Pga3dPoint(at.half * 0.6, at.shoulder + 0.035, at.z), Pga3dPoint(0, at.shoulder + 0.045, at.z))
    lower ++ upper
  }

  private def segmentAt(z: Double): Int = Math.clamp(stations.lastIndexWhere(_.z <= z + 1e-9), 0, stations.length - 2)

  /** @param low of the sill at least: over a wheel it is the arch */
  private def across(z: Double, low: Double): Array[Pga3dPoint] = {
    val i = segmentAt(z)
    val share = (z - stations(i).z) / (stations(i + 1).z - stations(i).z)
    Array.tabulate(rows + 1) { row =>
      val at = outlines(i)(row) + (outlines(i + 1)(row) - outlines(i)(row)) * share
      // the rows that the arch reaches are pushed up and go out with it a little
      val least = low + 0.012 * row
      if (row < 3 && at.y < least) Pga3dPoint(at.x + 0.012, least, at.z) else at
    }
  }

  private def archAt(z: Double): Double = arches.find(axle => Math.abs(z - axle) < archRadius - 1e-6).getOrElse(Double.NaN)

  private val sections: Array[(z: Double, low: Double, outline: Array[Pga3dPoint])] = {
    val found = ArrayBuffer.empty[(z: Double, low: Double)]
    def add(z: Double): Unit = {
      val axle = archAt(z)
      found += ((z = z, low = if (axle.isNaN) 0.0 else car.wheelRadius + Math.sqrt(archRadius * archRadius - (z - axle) * (z - axle))))
    }
    stations.foreach(station => add(station.z))
    if (version == 0) for (z <- posts; side <- Array(-postWidth / 2, postWidth / 2)) add(z + side)
    for (axle <- arches) {
      for (i <- 1 until archSteps) add(axle + archRadius * Math.cos(Math.PI * i / archSteps))
      for (side <- Array(-1.0, 1.0)) {
        found += ((z = axle + side * archRadius, low = 0.0))
        found += ((z = axle + side * archRadius, low = car.wheelRadius))
      }
    }
    // the sill goes up where an arch begins and down where it ends
    val ordered = found.toArray.sortBy(at => (at.z, if (arches.exists(axle => at.z < axle && at.z > axle - archRadius - 1e-6)) at.low else -at.low))
    val made = ordered.map(at => (z = at.z, low = at.low, outline = across(at.z, at.low)))
    if (rounded == 0) made
    else Array(end(made.head.outline, -rounded)) ++ made ++ Array(end(made.last.outline, rounded))
  }

  /** the outline a little smaller and farther out */
  private def end(outline: Array[Pga3dPoint], out: Double): (z: Double, low: Double, outline: Array[Pga3dPoint]) = {
    val middle = (outline(0).y + outline(rows).y) / 2
    (z = outline(0).z + out, low = 0.0, outline = outline.map(at => Pga3dPoint(at.x * endShare, middle + (at.y - middle) * 0.86, at.z + out)))
  }

  /** the outline of the flat end */
  def endOutline(isFront: Boolean): Array[Pga3dPoint] = if (isFront) sections.last.outline else sections.head.outline

  /** stations between two windows */
  private def posts: ArraySeq[Double] =
    (1 until stations.length - 1).filter(i => stations(i - 1).hasCabin && stations(i).hasCabin && stations(i + 1).hasCabin && stations(i).z > car.windowsFrom).map(stations(_).z).to(ArraySeq)

  def add(): Unit = {
    for ((back, front) <- sections.zip(sections.drop(1))) {
      val z = (back.z + front.z) / 2
      for (row <- 0 until rows) {
        val (made, tint) = lookOf(z, row)
        for (side <- Array(-1.0, 1.0)) {
          def at(section: Array[Pga3dPoint], number: Int): Pga3dPoint = Pga3dPoint(side * section(number).x, section(number).y, section(number).z)
          val corners = Array(at(back.outline, row), at(front.outline, row), at(front.outline, row + 1), at(back.outline, row + 1))
          shape.patch(made, tint, (if (side > 0) corners.reverse else corners)*)
        }
      }
      addUnder(back, front)
    }
    addEnd(sections.head.outline, isFront = false)
    addEnd(sections.last.outline, isFront = true)
  }

  /** what is under it, and the room of the wheels */
  private def addUnder(back: (z: Double, low: Double, outline: Array[Pga3dPoint]), front: (z: Double, low: Double, outline: Array[Pga3dPoint])): Unit = {
    val within = car.halfWidth - 0.36
    val floor = stations.map(_.bottom).min
    def at(x: Double, y: Double, z: Double): Pga3dPoint = Pga3dPoint(x, y, z)
    val isArch = back.low > 0 && front.low > 0
    val (from, to) = if (isArch) (within, within) else (back.outline(0).x, front.outline(0).x)
    def under(section: (z: Double, low: Double, outline: Array[Pga3dPoint])): Double = if (section.low > 0) floor else section.outline(0).y
    if (back.z < front.z) shape.patch(Matte, black, at(-from, under(back), back.z), at(from, under(back), back.z), at(to, under(front), front.z), at(-to, under(front), front.z))
    for (side <- Array(-1.0, 1.0)) {
      def seen(corners: Pga3dPoint*): Unit = shape.patch(Matte, black, (if (side > 0) corners else corners.reverse)*)
      val (a, b) = (back.outline(0), front.outline(0))
      if (isArch) {
        seen(at(side * within, a.y, a.z), at(side * a.x, a.y, a.z), at(side * b.x, b.y, b.z), at(side * within, b.y, b.z))
        seen(at(side * within, floor, a.z), at(side * within, a.y, a.z), at(side * within, b.y, b.z), at(side * within, floor, b.z))
      } else if (back.low != front.low) {
        val (low, high) = (Math.min(a.y, b.y), Math.max(a.y, b.y))
        // the wall looks at the wheel
        val wall = Array(at(side * within, low, a.z), at(side * a.x, low, a.z), at(side * a.x, high, a.z), at(side * within, high, a.z))
        seen((if (back.low < front.low) wall else wall.reverse)*)
      }
    }
  }

  private def addEnd(outline: Array[Pga3dPoint], isFront: Boolean): Unit = {
    val station = if (isFront) stations.last else stations.head
    val hasWindow = station.hasCabin && station.z >= car.windowsFrom
    def face(finish: ThingFinish, color: LinearColor, from: Int, to: Int): Unit = {
      val right = outline.slice(from, to + 1)
      val around = right ++ right.reverse.map(at => Pga3dPoint(-at.x, at.y, at.z))
      shape.patch(finish, color, (if (isFront) around else around.reverse)*)
    }
    if (hasWindow) {
      face(finish, color, 0, 3)
      face(Glass, pane, 3, 4)
      face(finish, color, 4, rows)
    } else face(finish, color, 0, rows)
  }

  private def lookOf(z: Double, row: Int): (ThingFinish, LinearColor) = {
    val i = segmentAt(z)
    val (back, front) = (stations(i), stations(i + 1))
    val hasWindow = back.z >= car.windowsFrom && z > stations.head.z && z < stations.last.z
    val isGlass = hasWindow && (row match {
      case 3 => back.hasCabin
      case 5 | 6 => back.hasCabin != front.hasCabin || Math.abs(back.roof - front.roof) > 0.4
      case _ => false
    })
    val isPost = version == 0 && row == 3 && posts.exists(post => Math.abs(z - post) < postWidth / 2)
    if (row == 2 && car.isSmall && (i == 0 || i == stations.length - 2)) (if (i == 0) (TailLight, red) else (HeadLight, lamp))
    else if (isGlass && !isPost) (Glass, pane)
    else if (isPost) (Gloss, black)
    else if (row == 0 && car.hasDarkSills) (Matte, dark)
    else if (car.isPublic && (row == 2 || row == 4)) (CarBand, LinearColor.white)
    else if (car.isPublic && row > 4) (Matte, roof)
    else (finish, color)
  }

  /** a line across the side of a car from the sill to the windows, as around a door */
  def line(side: Double, z: Double, width: Double, color: LinearColor): Unit = {
    val axle = archAt(z)
    val low = if (axle.isNaN) 0.0 else car.wheelRadius + Math.sqrt(archRadius * archRadius - (z - axle) * (z - axle))
    val outline = across(z, low)
    for (row <- 0 until 3) {
      def at(number: Int, along: Double): Pga3dPoint = Pga3dPoint(side * (outline(number).x + 0.003), outline(number).y, z + along)
      val corners = Array(at(row, -width / 2), at(row, width / 2), at(row + 1, width / 2), at(row + 1, -width / 2))
      shape.patch(ThingFinish.Matte, color, (if (side > 0) corners.reverse else corners)*)
    }
  }
}


private object CarSkin {
  inline val rows = 7
  /** how much narrower the flat end is than the last station */
  inline val endShare = 0.92
  private inline val archSteps = 8
  private inline val postWidth = 0.09

  val black: LinearColor = LinearColor(0.008, 0.008, 0.009)
  val dark: LinearColor = LinearColor(0.02, 0.02, 0.022)
  /** of lamps by day */
  val red: LinearColor = LinearColor(0.5, 0.01, 0.008)
  val lamp: LinearColor = LinearColor(0.6, 0.62, 0.63)
  /** of a bus or a tram, with what stands on it */
  private val roof = LinearColor(0.27, 0.27, 0.265)
  private val pane = LinearColor(0.006, 0.008, 0.01)
}

package me.kright.prostor.light.shadow

import me.kright.gametools.flatarray.FlatBuffer
import me.kright.prostor.light.{LampCandela, LampVolume, given}

import scala.collection.mutable.ArrayBuffer

/** How brightly the lamps of a [[LampMaps]] light a precise box.
 *
 * @param candela null: as many as give 1 lx at the reach, which is where the brightest direction does if a program says nothing else */
private[light] final class LampLux(val lamps: ArrayBuffer[MappedLamp], val volumes: FlatBuffer[LampVolume], candela: LampCandela | Null) {
  /** The most of the middle of a ball and of its side that is the nearest to the axis of the lamp; 0 for a lamp that casts no shadow or stands in the ball. */
  def in(number: Int, x: Double, y: Double, z: Double, radius: Double): Double = {
    if (!lamps(number).casts) return 0

    val volume = volumes(number)
    val (toX, toY, toZ) = (x - volume.place.x, y - volume.place.y, z - volume.place.z)
    val square = toX * toX + toY * toY + toZ * toZ
    val part = square / (volume.reach * volume.reach)
    if (part >= 1 || radius * radius >= LampLux.largest * LampLux.largest * square) return 0

    val brightest = if (candela == null) volume.reach * volume.reach else {
      val metres = Math.sqrt(square)
      most(number, candela, volume.axis.x, volume.axis.y, volume.axis.z, toX / metres, toY / metres, toZ / metres, sine = radius / metres)
    }
    brightest * (1 - part * part) * (1 - part * part) / square
  }

  /** candela
   *
   * @param toX  a unit vector to the middle of the ball, as the others
   * @param sine of the angle from there to its side */
  private def most(number: Int, candela: LampCandela, axisX: Double, axisY: Double, axisZ: Double, toX: Double, toY: Double, toZ: Double, sine: Double): Double = {
    val cosine = Math.sqrt(1 - sine * sine)
    val along = toX * axisX + toY * axisY + toZ * axisZ
    val atSide = if (along >= cosine) candela.candela(number, axisX, axisY, axisZ) else {
      // the middle turned towards the axis
      val ofAxis = sine / Math.sqrt(Math.max(1 - along * along, 1e-12))
      val ofMiddle = cosine - along * ofAxis
      candela.candela(number, toX * ofMiddle + axisX * ofAxis, toY * ofMiddle + axisY * ofAxis, toZ * ofMiddle + axisZ * ofAxis)
    }
    Math.max(atSide, candela.candela(number, toX, toY, toZ))
  }
}


private[light] object LampLux {
  /** of the way to a lamp: a ball that is larger takes a face too wide */
  private inline val largest = 0.9
}

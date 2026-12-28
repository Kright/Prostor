package me.kright.prostor.light

import me.kright.gametools.flatarray.FlatDoubleSerializer
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}

/** Where a lamp gives light: a ball, of which a cone is cut.
 *
 * @param reach  the radius of the ball, 0 for no lamp
 * @param axis   of the cone, a unit vector
 * @param cosine of the angle from the axis to the side of the cone, -1 when it is the whole ball
 * @param window what of the cone is lit; only the maps of shadows look at it */
final case class LampVolume(place: Pga3dPoint, reach: Double, axis: Pga3dVector, cosine: Double, window: LampWindow = LampWindow.none) derives FlatDoubleSerializer, CanEqual {
  val sine: Double = Math.sqrt(1 - cosine * cosine)

  /** its light goes where that of the other one does, and their maps of shadows are the same: one that shines all around may turn, by which its place differs in its last bits. No objects are made of what is compared */
  inline def coversAs(other: LampVolume): Boolean = {
    val most = if (cosine == -1) 1e-6 else 0.0
    Math.abs(place.x - other.place.x) <= most && Math.abs(place.y - other.place.y) <= most && Math.abs(place.z - other.place.z) <= most &&
      reach == other.reach && cosine == other.cosine &&
      (cosine == -1 || axis.x == other.axis.x && axis.y == other.axis.y && axis.z == other.axis.z && window.isSame(other.window))
  }

  /** may it shine into a ball, or is it nearer to it than [[LampVolume.beside]] */
  inline def isReaching(x: Double, y: Double, z: Double, radius: Double): Boolean = {
    val (dx, dy, dz) = (x - place.x, y - place.y, z - place.z)
    dx * dx + dy * dy + dz * dz < (reach + radius) * (reach + radius) &&
      (isConeMeeting(dx, dy, dz, radius) || dx * dx + dy * dy + dz * dz < (radius + LampVolume.beside) * (radius + LampVolume.beside))
  }

  /** does it shine into all of a cube whose middle is at (x, y, z) from the lamp; it may say no to one near its side
   *
   * @param half of the side of the cube */
  inline def isAllOver(x: Double, y: Double, z: Double, half: Double): Boolean = {
    val (toX, toY, toZ) = (Math.abs(x) + half, Math.abs(y) + half, Math.abs(z) + half)
    toX * toX + toY * toY + toZ * toZ < reach * reach && (cosine == -1 || {
      val along = x * axis.x + y * axis.y + z * axis.z
      Math.sqrt(Math.max(x * x + y * y + z * z - along * along, 0)) * cosine - along * sine < -half * Math.sqrt(3)
    })
  }

  /** does the cone, however long, meet a ball whose middle is at (x, y, z) from the lamp */
  inline def isConeMeeting(x: Double, y: Double, z: Double, radius: Double): Boolean = {
    val along = x * axis.x + y * axis.y + z * axis.z
    val square = x * x + y * y + z * z
    val across = Math.sqrt(Math.max(square - along * along, 0))
    val fromSide = across * cosine - along * sine
    // for what is far behind a cone its nearest place is the top
    if (fromSide <= 0 || along * cosine + across * sine > 0) fromSide <= radius else square <= radius * radius
  }

  /** does the cone, however long, meet a cube of the world whose middle is at (x, y, z) from the lamp; it may say yes to one that is near, and does within
   * [[LampVolume.beside]] of the lamp
   *
   * @param half of its side */
  inline def isConeMeetingCube(x: Double, y: Double, z: Double, half: Double): Boolean = {
    Math.max(Math.abs(x), Math.max(Math.abs(y), Math.abs(z))) < half + LampVolume.beside || isConeMeeting(x, y, z, radius = half * Math.sqrt(3)) && (cosine <= 0 || {
      val along = x * axis.x + y * axis.y + z * axis.z
      val across = Math.sqrt(Math.max(x * x + y * y + z * z - along * along, 0))
      // the plane that touches the cone on the side of the cube; its normal, times `across`
      val nx = cosine * (x - along * axis.x) - sine * across * axis.x
      val ny = cosine * (y - along * axis.y) - sine * across * axis.y
      val nz = cosine * (z - along * axis.z) - sine * across * axis.z
      x * nx + y * ny + z * nz <= half * (Math.abs(nx) + Math.abs(ny) + Math.abs(nz))
    })
  }
}


object LampVolume {
  val none: LampVolume = LampVolume(Pga3dPoint(0, 0, 0), reach = 0, axis = Pga3dVector(0, 0, 1), cosine = -1)

  /** m: so near to a lamp, behind it too, its light is asked for. A cube of air is lit in part when its middle, by which its cell is found, is behind the lamp */
  inline val beside = 1.5

  /** a [[LampRow]] has its turn in 16 bits */
  inline val turnError = 2e-4

  /** Put into a grid it makes no object.
   *
   * @param pose a normalized motor: the lamp shines along its z axis */
  inline def of(lamp: Lamp, pose: Pga3dMotor): LampVolume = {
    LampVolume(pose.origin, lamp.reach, pose.axisZ, cosine = Math.cos(Math.min(lamp.beam.outer + turnError, Math.PI)), LampWindow.of(lamp.beam, pose.axisX))
  }
}

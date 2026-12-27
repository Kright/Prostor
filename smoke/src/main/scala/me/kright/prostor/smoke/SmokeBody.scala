package me.kright.prostor.smoke

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}

/** What pushes the air aside, drags some of it along and keeps the middles of puffs out: a car. The air feels three balls in a row along the box. Made by
 * `body(box)` of a [[Smoke]], closed when it is no more.
 *
 * @param box   in the axes of the pose
 * @param cabin the same, where no smoke gets in; null if nobody looks out of it */
final class SmokeBody private[smoke](val box: Pga3dAABB, val cabin: Pga3dAABB | Null = null) extends AutoCloseable {
  private val half = box.halfSize
  private val inPose = box.center
  private val isLongerAcross = half.x > half.z
  private val ballRadius = 0.5 * (half.y + Math.min(half.x, half.z)) * 1.2
  private val ballsApart = Math.max(Math.max(half.x, half.z) - ballRadius, 0)

  private var hasPose = false
  private var before = Pga3dMotor.id
  private var pose = Pga3dMotor.id
  private var velocity = Pga3dVector.zero
  private val wake = new Wake

  private[smoke] var isClosed = false

  /** at the moment of [[goTo]] */
  private val middle, axisX, axisY, axisZ = new MutableVector

  /** where it is at the end of the next `advance`; until then it goes there evenly. It stays where it was last told to be. */
  def move(pose: Pga3dMotor, velocity: Pga3dVector): Unit = {
    if (!hasPose) before = pose
    this.pose = pose
    this.velocity = velocity
    hasPose = true
  }

  /** nothing feels it any more, its wake is gone too */
  override def close(): Unit = isClosed = true

  private[smoke] def hasCabin: Boolean = hasPose && cabin != null

  /** of the pose, not of its cabin */
  private[smoke] def squareFrom(eye: Pga3dPoint): Double = {
    val at = pose.origin
    val (dx, dy, dz) = (at.x - eye.x, at.y - eye.y, at.z - eye.z)
    dx * dx + dy * dy + dz * dz
  }

  /** the cabin at the end of the last `advance`, metres from `origin` */
  private[smoke] def cabinFrom(origin: Pga3dPoint): SmokeCabin = {
    val box = cabin.nn
    val size = box.halfSize
    SmokeCabin(pose.sandwich(box.center).toPointUnsafe - origin, size.x.toFloat, pose.axisX, size.y.toFloat, pose.axisY, size.z.toFloat, pose.axisZ)
  }

  /** @param share of the way of this `advance` */
  private[smoke] def goTo(share: Double, seconds: Double): Unit = {
    if (!hasPose) return
    val now = before.nlerp(pose, share)
    val x = now.axisX
    val y = now.axisY
    val z = now.axisZ
    axisX.set(x)
    axisY.set(y)
    axisZ.set(z)
    // through a sandwich, too long for HotSpot to inline, it would be objects
    middle.set((now.origin - Pga3dPoint(0, 0, 0)) + x * inPose.x + y * inPose.y + z * inPose.z)
    leaveWake(seconds)
  }

  /** the end of an `advance` */
  private[smoke] def arrive(): Unit = before = pose

  private[smoke] def reset(): Unit = {
    wake.clear()
    before = pose
  }

  /** the flow around three balls that move, and the wake */
  private[smoke] def addTo(flow: AirFlow, atX: Double, atY: Double, atZ: Double): Unit = {
    if (!hasPose) return
    wake.addTo(flow, atX, atY, atZ)
    val dx = atX - middle.x
    val dy = atY - middle.y
    val dz = atZ - middle.z
    val reach = ballsApart + 6 * ballRadius
    if (dx * dx + dy * dy + dz * dz > reach * reach || velocity.normSquare < 0.01) return

    val along = if (isLongerAcross) axisX else axisZ
    FastRange.cfor(-1, _ <= 1, _ + 1) { ball =>
      val fromX = dx - along.x * ball * ballsApart
      val fromY = dy - along.y * ball * ballsApart
      val fromZ = dz - along.z * ball * ballsApart
      val square = fromX * fromX + fromY * fromY + fromZ * fromZ
      val distance = Math.sqrt(Math.max(square, 0.3 * ballRadius * ballRadius))
      val share = 0.5 * ballRadius * ballRadius * ballRadius / (Math.max(square, ballRadius * ballRadius) * distance)
      val away = 3 * (velocity.x * fromX + velocity.y * fromY + velocity.z * fromZ) / (distance * distance)
      flow.add(share * (away * fromX - velocity.x), share * (away * fromY - velocity.y), share * (away * fromZ - velocity.z))
    }
  }

  /** Moves a place inside the box to its nearest side; under the box only if there is room over the ground.
   *
   * @param later s after [[goTo]]
   * @param lowest the height a place has to keep, m */
  private[smoke] def keepOut(place: MutableVector, later: Double, lowest: Double): Unit = {
    if (!hasPose) return
    val dx = place.x - middle.x - velocity.x * later
    val dy = place.y - middle.y - velocity.y * later
    val dz = place.z - middle.z - velocity.z * later
    val acrossX = axisX.dot(dx, dy, dz)
    val acrossY = axisY.dot(dx, dy, dz)
    val acrossZ = axisZ.dot(dx, dy, dz)
    val inX = half.x - Math.abs(acrossX)
    val inY = half.y - Math.abs(acrossY)
    val inZ = half.z - Math.abs(acrossZ)
    if (inX <= 0 || inY <= 0 || inZ <= 0) return

    val hasRoomBelow = place.y - acrossY - half.y > lowest
    val outY = if (acrossY > 0 || hasRoomBelow) inY else half.y - acrossY
    if (inX <= inZ && inX <= outY) push(place, axisX, Math.copySign(inX, acrossX))
    else if (inZ <= outY) push(place, axisZ, Math.copySign(inZ, acrossZ))
    else push(place, axisY, if (acrossY > 0 || hasRoomBelow) Math.copySign(inY, acrossY) else outY)
  }

  private def push(place: MutableVector, way: MutableVector, metres: Double): Unit = {
    place.add(way.x * metres, way.y * metres, way.z * metres)
  }

  private def leaveWake(seconds: Double): Unit = {
    val speed = Math.max(Math.sqrt(velocity.x * velocity.x + velocity.z * velocity.z), 1e-6)
    val wayX = velocity.x / speed
    val wayZ = velocity.z / speed
    val extent = 0.8 * (Math.abs(wayX * axisX.x + wayZ * axisX.z) * half.x + Math.abs(wayX * axisZ.x + wayZ * axisZ.z) * half.z)
    wake.follow(middle.x - wayX * extent, middle.y, middle.z - wayZ * extent, velocity, width = 2 * Math.min(half.x, half.z), seconds)
  }
}

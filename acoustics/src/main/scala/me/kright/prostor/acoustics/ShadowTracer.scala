package me.kright.prostor.acoustics

import me.kright.prostor.acoustics.CStructs.*

import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.{JAVA_FLOAT, JAVA_INT}

/** Asks what stands between a listener and a source; one for each thread that asks. The answer lies in its fields. */
private[acoustics] final class ShadowTracer(context: PhononContext, walls: Walls) {
  /** how much of the pressure comes through */
  var low, middle, high = 1.0
  var behind: String | Null = null
  /** where the two are when they have been taken out of a ground that is coarser than what stands on it */
  var listenerY, sourceY = 0.0

  private val listener, source = context.arena.allocate(JAVA_FLOAT, 3)
  private val points = context.arena.allocate(JAVA_FLOAT, 3L * ShadowTracer.points)
  private val answer = context.arena.allocate(shadow)
  /** of each point, by the boxes */
  private val lows, middles, highs = new Array[Double](ShadowTracer.points)
  private val outside = new Array[Boolean](ShadowTracer.points)

  for (i <- 0 until ShadowTracer.points) {
    points.setAtIndex(JAVA_FLOAT, 3L * i, ShadowTracer.xs(i).toFloat)
    points.setAtIndex(JAVA_FLOAT, 3L * i + 1, ShadowTracer.ys(i).toFloat)
    points.setAtIndex(JAVA_FLOAT, 3L * i + 2, ShadowTracer.zs(i).toFloat)
  }

  /** From the listener to a source that is a ball, metres in the world. Seen from afar the ball is taken for a larger one, [[ShadowTracer.ball]].
   *
   * @param radius of the source, 0 for a point */
  def trace(fromX: Double, fromY: Double, fromZ: Double, toX: Double, toY: Double, toZ: Double, radius: Double): Unit = {
    val metres = Math.sqrt((toX - fromX) * (toX - fromX) + (toY - fromY) * (toY - fromY) + (toZ - fromZ) * (toZ - fromZ))
    val ball = if (radius == 0) 0 else ShadowTracer.ball(radius, metres)
    behind = null
    java.util.Arrays.fill(lows, 1.0)
    java.util.Arrays.fill(middles, 1.0)
    java.util.Arrays.fill(highs, 1.0)
    java.util.Arrays.fill(outside, true)
    askMeshes(fromX, fromY, fromZ, toX, toY, toZ, ball)
    val boxes = walls.moving
    var i = 0
    while (i < boxes.length) {
      askBox(boxes(i), fromX, fromY, fromZ, toX, toY, toZ, ball)
      i += 1
    }
    average()
  }

  private def askMeshes(fromX: Double, fromY: Double, fromZ: Double, toX: Double, toY: Double, toZ: Double, radius: Double): Unit = {
    listenerY = fromY
    sourceY = toY
    val standing = walls.standing
    if (standing.length == 0) return
    write(fromX, fromY, fromZ, listener)
    write(toX, toY, toZ, source)
    PhononLibrary.sceneGetShadow.invokeExact(walls.scene, listener, source, radius.toFloat, ShadowTracer.points, points, answer): Unit
    listenerY = answer.get(JAVA_FLOAT, ShadowTracer.listenerAt + 4)
    sourceY = answer.get(JAVA_FLOAT, ShadowTracer.sourceAt + 4)
    val placed = answer.get(JAVA_INT, ShadowTracer.placedAt)
    val seen = answer.get(JAVA_INT, ShadowTracer.seenAt)
    val mesh = answer.get(JAVA_INT, ShadowTracer.meshAt)
    if (mesh >= 0 && mesh < standing.length) behind = standing(mesh).mesh.name
    var i = 0
    while (i < ShadowTracer.points) {
      outside(i) = (placed >>> i & 1) != 0
      if ((seen >>> i & 1) == 0) {
        lows(i) = answer.get(JAVA_FLOAT, ShadowTracer.transmissionAt)
        middles(i) = answer.get(JAVA_FLOAT, ShadowTracer.transmissionAt + 4)
        highs(i) = answer.get(JAVA_FLOAT, ShadowTracer.transmissionAt + 8)
      }
      i += 1
    }
  }

  private def askBox(box: MovingBox, fromX: Double, fromY: Double, fromZ: Double, toX: Double, toY: Double, toZ: Double, radius: Double): Unit = {
    val place = box.standing
    if (place.isAside(fromX, fromY, fromZ, toX, toY, toZ, radius)) return
    if (place.contains(fromX, fromY, fromZ) || place.contains(toX, toY, toZ)) return
    var i = 0
    while (i < ShadowTracer.points) {
      val x = toX + radius * ShadowTracer.xs(i)
      val y = toY + radius * ShadowTracer.ys(i)
      val z = toZ + radius * ShadowTracer.zs(i)
      if (place.isBetween(toX, toY, toZ, x, y, z)) outside(i) = false
      else if (place.isBetween(fromX, fromY, fromZ, x, y, z)) {
        lows(i) *= box.material.transmission.low
        middles(i) *= box.material.transmission.middle
        highs(i) *= box.material.transmission.high
        if (behind == null) behind = box.name
      }
      i += 1
    }
  }

  private def average(): Unit = {
    var count = 0
    low = 0
    middle = 0
    high = 0
    var i = 0
    while (i < ShadowTracer.points) {
      if (outside(i)) {
        count += 1
        low += Math.max(lows(i), ShadowTracer.least.low)
        middle += Math.max(middles(i), ShadowTracer.least.middle)
        high += Math.max(highs(i), ShadowTracer.least.high)
      }
      i += 1
    }
    low /= count
    middle /= count
    high /= count
  }

  private def write(x: Double, y: Double, z: Double, to: MemorySegment): Unit = {
    to.set(JAVA_FLOAT, 0, x.toFloat)
    to.set(JAVA_FLOAT, 4, y.toFloat)
    to.set(JAVA_FLOAT, 8, z.toFloat)
  }
}


private[acoustics] object ShadowTracer {
  /** −15, −21 and −24 dB: so much goes round what stands there, for the longer waves more */
  val least: AcousticBands = AcousticBands(0.178, 0.089, 0.063)

  /** Metres. A sound passes into a shadow as its ball does: with the small one of an exhaust it would be switched off. Never so large that it comes near the ears. */
  def ball(radius: Double, metres: Double): Double = Math.max(radius, Math.min(2.0, metres / 3))

  private val listenerAt = shadow.offset("listener")
  private val sourceAt = shadow.offset("source")
  private val placedAt = shadow.offset("placed")
  private val seenAt = shadow.offset("seen")
  private val transmissionAt = shadow.offset("transmission")
  private val meshAt = shadow.offset("mesh")

  /** in a ball of the radius 1, its middle first, which nothing can part from itself */
  private inline val points = 32
  private val xs, ys, zs = new Array[Double](points)
  for (i <- 1 until points) {
    val y = 1 - 2 * (i - 0.5) / (points - 1)
    val angle = Math.PI * (1 + Math.sqrt(5)) * i
    // so that shells of one thickness get what they hold; the step of 7 leaves no order between the height and the distance
    val far = Math.cbrt((i * 7 % (points - 1) + 0.5) / (points - 1))
    xs(i) = far * Math.sqrt(1 - y * y) * Math.cos(angle)
    ys(i) = far * y
    zs(i) = far * Math.sqrt(1 - y * y) * Math.sin(angle)
  }
}

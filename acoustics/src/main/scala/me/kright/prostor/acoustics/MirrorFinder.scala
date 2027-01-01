package me.kright.prostor.acoustics

/** Picks out of all that stands the few triangles behind which images of a place may be heard within the next moments, plane by plane, and looks what hides those from the listener or the place. By the
 * thread of the rays. */
private[acoustics] final class MirrorFinder(walls: Walls, tracer: ShadowTracer) {
  private val found = new Array[Double](MirrorFinder.numbers)
  /** m², how far each is from where its plane mirrors */
  private val offs = new Array[Double](MirrorFinder.most)
  private var count = 0
  private val told = new Array[Double](MirrorFinder.numbers)
  private val isTold = new Array[Boolean](MirrorFinder.most)
  /** where a plane mirrors, and how far that is off the listener and the place */
  private var x, y, z, fromListener, fromPlace = 0.0
  /** what is let through on the way to it, there and back */
  private var low, middle, high = 1.0

  /** @param to how many numbers there are, this one too, and then triangles, those of a plane beside each other */
  def find(listenerX: Double, listenerY: Double, listenerZ: Double, placeX: Double, placeY: Double, placeZ: Double, to: SharedNumbers): Unit = {
    count = 0
    val (middleX, middleZ) = ((listenerX + placeX) / 2, (listenerZ + placeZ) / 2)
    for (standing <- walls.standing) {
      val numbers = standing.upright.numbers
      standing.upright.around(middleX, middleZ, MirrorImages.farthest / 2 + MirrorFinder.ahead) { at =>
        if (mirrors(numbers, at + WallTriangle.normal, listenerX, listenerY, listenerZ, placeX, placeY, placeZ, MirrorImages.farthest + 2 * MirrorFinder.ahead)) {
          val off = offTriangle(numbers, at, x, y, z)
          if (off < MirrorFinder.ahead * MirrorFinder.ahead) keep(numbers, at, off)
        }
      }
    }

    var end = 1
    java.util.Arrays.fill(isTold, false)
    for (first <- 0 until count if !isTold(first)) {
      val from = first * MirrorFinder.size
      mirrors(found, from + WallTriangle.normal, listenerX, listenerY, listenerZ, placeX, placeY, placeZ, Double.PositiveInfinity)
      look(listenerX, listenerY, listenerZ, placeX, placeY, placeZ, from)
      for (i <- first until count if !isTold(i) && isSame(from, i * MirrorFinder.size)) {
        isTold(i) = true
        System.arraycopy(found, i * MirrorFinder.size, told, end, WallTriangle.size)
        told(end + MirrorFinder.plane) = first
        told(end + MirrorFinder.open) = low
        told(end + MirrorFinder.open + 1) = middle
        told(end + MirrorFinder.open + 2) = high
        end += MirrorFinder.size
      }
    }
    told(0) = end
    to.write(told, end)
  }

  /** whether both are on one side of the plane and the image is near enough */
  private def mirrors(numbers: Array[Double], plane: Int, listenerX: Double, listenerY: Double, listenerZ: Double, placeX: Double, placeY: Double, placeZ: Double, most: Double): Boolean = {
    val (normalX, normalY, normalZ, distance) = (numbers(plane), numbers(plane + 1), numbers(plane + 2), numbers(plane + 3))
    fromListener = normalX * listenerX + normalY * listenerY + normalZ * listenerZ - distance
    fromPlace = normalX * placeX + normalY * placeY + normalZ * placeZ - distance
    val (alongX, alongY, alongZ) = (listenerX - placeX, listenerY - placeY, listenerZ - placeZ)
    val square = alongX * alongX + alongY * alongY + alongZ * alongZ + 4 * fromListener * fromPlace
    if (fromListener * fromPlace <= 0 || square > most * most) return false
    val share = fromPlace / (fromPlace + fromListener)
    x = placeX - normalX * fromPlace + (alongX - normalX * (fromListener - fromPlace)) * share
    y = placeY - normalY * fromPlace + (alongY - normalY * (fromListener - fromPlace)) * share
    z = placeZ - normalZ * fromPlace + (alongZ - normalZ * (fromListener - fromPlace)) * share
    true
  }

  /** at least so far, squared: by its box */
  private def offTriangle(numbers: Array[Double], at: Int, atX: Double, atY: Double, atZ: Double): Double = {
    val (offX, offY, offZ) = (offSide(numbers, at, atX), offSide(numbers, at + 1, atY), offSide(numbers, at + 2, atZ))
    offX * offX + offY * offY + offZ * offZ
  }

  private def offSide(numbers: Array[Double], at: Int, place: Double): Double = {
    val (a, b, c) = (numbers(at), numbers(at + 3), numbers(at + 6))
    Math.max(0.0, Math.max(Math.min(a, Math.min(b, c)) - place, place - Math.max(a, Math.max(b, c))))
  }

  /** the nearest ones, if there are too many */
  private def keep(numbers: Array[Double], at: Int, off: Double): Unit = {
    var to = count
    if (count < MirrorFinder.most) count += 1 else {
      to = offs.indices.maxBy(offs(_))
      if (offs(to) <= off) return
    }
    offs(to) = off
    System.arraycopy(numbers, at, found, to * MirrorFinder.size, WallTriangle.size)
  }

  /** what stands before the middle of the patch, as much of it as hides a ball a little before the wall */
  private def look(listenerX: Double, listenerY: Double, listenerZ: Double, placeX: Double, placeY: Double, placeZ: Double, from: Int): Unit = {
    val side = Math.signum(fromPlace)
    val before = MirrorFinder.before * side
    val (ballX, ballY, ballZ) = (x + before * found(from + WallTriangle.normal), y + before * found(from + WallTriangle.normal + 1), z + before * found(from + WallTriangle.normal + 2))
    low = 1
    middle = 1
    high = 1
    lookFrom(listenerX, listenerY, listenerZ, ballX, ballY, ballZ, from)
    lookFrom(placeX, placeY, placeZ, ballX, ballY, ballZ, from)
  }

  private def lookFrom(eyeX: Double, eyeY: Double, eyeZ: Double, ballX: Double, ballY: Double, ballZ: Double, from: Int): Unit = if (!isHiddenAlong(eyeX, eyeY, eyeZ, ballX, ballY, ballZ, from)) {
    tracer.trace(eyeX, eyeY, eyeZ, ballX, ballY, ballZ, MirrorFinder.before)
    low *= tracer.low
    middle *= tracer.middle
    high *= tracer.high
  }

  /** by another of the found ones that lies along it and is met beside the patch: [[MirrorPatch.hideBehind]] tells that in each block, and a look would be late for a gap */
  private def isHiddenAlong(eyeX: Double, eyeY: Double, eyeZ: Double, ballX: Double, ballY: Double, ballZ: Double, from: Int): Boolean = {
    val own = from + WallTriangle.normal
    var i = 0
    while (i < count) {
      val at = i * MirrorFinder.size
      val plane = at + WallTriangle.normal
      val along = found(own) * found(plane) + found(own + 1) * found(plane + 1) + found(own + 2) * found(plane + 2)
      if (Math.abs(along) > MirrorPatch.alike) {
        val eye = found(plane) * eyeX + found(plane + 1) * eyeY + found(plane + 2) * eyeZ - found(plane + 3)
        val ball = found(plane) * ballX + found(plane + 1) * ballY + found(plane + 2) * ballZ - found(plane + 3)
        if (eye * ball < 0) {
          val share = eye / (eye - ball)
          val (metX, metY, metZ) = (eyeX + (ballX - eyeX) * share, eyeY + (ballY - eyeY) * share, eyeZ + (ballZ - eyeZ) * share)
          // square to the plane from the patch
          val (besideX, besideY, besideZ) = (ballX - ball * found(plane) - metX, ballY - ball * found(plane + 1) - metY, ballZ - ball * found(plane + 2) - metZ)
          if (besideX * besideX + besideY * besideY + besideZ * besideZ < MirrorFinder.beside * MirrorFinder.beside &&
            offTriangle(found, at, metX, metY, metZ) < MirrorFinder.before * MirrorFinder.before) return true
        }
      }
      i += 1
    }
    false
  }

  /** the same plane, on whatever side its front is, near where it mirrors */
  private def isSame(one: Int, other: Int): Boolean = {
    val (a, b) = (one + WallTriangle.normal, other + WallTriangle.normal)
    val along = found(a) * found(b) + found(a + 1) * found(b + 1) + found(a + 2) * found(b + 2)
    Math.abs(along) > 0.9999 && Math.abs(found(b) * x + found(b + 1) * y + found(b + 2) * z - found(b + 3)) < 0.01
  }
}


private[acoustics] object MirrorFinder {
  /** triangles of a place */
  inline val most = 128
  /** of a triangle: its plane, and in three bands what is let through on the way there and back */
  inline val plane = WallTriangle.size
  inline val open = plane + 1
  inline val size = open + 3
  inline val numbers = 1 + most * size
  /** Metres that anything may go until the next look, and the largest patch: rays of echoes come between two looks. */
  private inline val ahead = 8.0
  /** metres */
  private inline val before = 0.3
  private inline val beside = 1.0
}

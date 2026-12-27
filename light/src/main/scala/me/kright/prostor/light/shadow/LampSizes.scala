package me.kright.prostor.light.shadow

import me.kright.gametools.mathutil.{Bisection, FastRange}
import me.kright.prostor.light.{LampMapsReport, LampShadows}

import java.util.Arrays

/** How large the map of each lamp is: by its distance, and less if all do not fit into the budget of bytes. In each frame [[begin]], then [[want]] or
 * [[wantNothing]] for each lamp, then [[fit]]. */
private[light] final class LampSizes(val settings: LampShadows, report: LampMapsReport) {
  val lamps: LampColumns = new LampColumns
  /** the largest side the budget allows */
  private var allowed = settings.side
  /** of all lamps that want such a side, by its level */
  private val facesOf = new Array[Long](ShadowTile.levelOf(ShadowTile.pageSide) + 1)
  /** by distance: faces of the lamps that are so far */
  private val facesAt = new Array[Long](LampSizes.rings)
  /** the lamps of one ring, and how far they are, sorted */
  private var ofRing = new Array[Int](64)
  private var metresOfRing = new Array[Double](64)

  def begin(): Unit = Arrays.fill(facesOf, 0)

  /** @param cosine of a half of the angle of its light */
  def want(lamp: Int, metres: Double, cosine: Double): Unit = {
    val hadFaces = lamps.faces(lamp)
    val faces = LampMap.facesOf(cosine)
    val most = LampSizes.scaledSide(if (faces == 6 || cosine > LampSizes.narrow) settings.side / 2 else settings.side, lamps.mapScale(lamp), settings.side)
    val next = LampSizes.sideAt(most, metres)
    val before = lamps.wanted(lamp)
    val wanted = if (hadFaces == faces && next < before) Math.min(LampSizes.sideAt(most, metres / LampSizes.slack), before) else next
    lamps.metres(lamp) = metres
    lamps.faces(lamp) = faces
    lamps.wanted(lamp) = wanted
    facesOf(ShadowTile.levelOf(wanted)) += faces
  }

  def wantNothing(lamp: Int): Unit = {
    lamps.faces(lamp) = 0
    lamps.wanted(lamp) = 0
  }

  /** @param texels  there is room for
   *  @param changed takes the lamps that have another side than before */
  inline def fit(texels: Long)(inline changed: Int => Unit): Unit = {
    val end = endOfMaps(texels)
    for (lamp <- FastRange(lamps.count)) {
      val side = sideWithin(lamp, end)
      if (side != lamps.side(lamp)) {
        lamps.side(lamp) = side
        changed(lamp)
      }
    }
  }

  /** the steps of [[fit]], which is inline
   *
   * @return metres from which on no lamp has a map */
  def endOfMaps(texels: Long): Double = {
    while (allowed > ShadowTile.leastSide && texelsWith(allowed) > texels) allowed /= 2
    while (allowed < settings.side && texelsWith(2 * allowed) <= texels * 9 / 10) allowed *= 2
    report.wanted = texelsWith(settings.side) * 2.0 / (1 << 20)
    report.smaller = 0
    report.withoutMap = 0
    if (texelsWith(allowed) <= texels) Double.PositiveInfinity else firstWithout(texels / (ShadowTile.leastSide * ShadowTile.leastSide))
  }

  def sideWithin(lamp: Int, end: Double): Int = {
    val wanted = lamps.wanted(lamp)
    val side = if (lamps.metres(lamp) < end) Math.min(wanted, allowed) else 0
    if (side < wanted) {
      if (side == 0) report.withoutMap += 1 else report.smaller += 1
    }
    side
  }

  private def texelsWith(most: Int): Long = {
    var sum = 0L
    for (level <- FastRange(facesOf.length)) {
      val side = Math.min(ShadowTile.leastSide << level, most).toLong
      sum += facesOf(level) * side * side
    }
    sum
  }

  /** @param room faces of the least side that fit
   *  @return metres to the nearest lamp that finds none, though all maps are the least */
  private def firstWithout(room: Long): Double = {
    var farthest = 0.0
    for (i <- FastRange(lamps.count)) if (lamps.wanted(i) > 0) farthest = Math.max(farthest, lamps.metres(i))
    val perMetre = if (farthest > 0) (LampSizes.rings - 1) / farthest else 0
    Arrays.fill(facesAt, 0)
    for (i <- FastRange(lamps.count)) if (lamps.wanted(i) > 0) facesAt((lamps.metres(i) * perMetre).toInt) += lamps.faces(i)
    var ring = 0
    var nearer = 0L
    while (nearer + facesAt(ring) <= room) {
      nearer += facesAt(ring)
      ring += 1
    }

    // it is in this ring, where they are few
    var count = 0
    for (i <- FastRange(lamps.count)) if (lamps.wanted(i) > 0 && (lamps.metres(i) * perMetre).toInt == ring) {
      if (count == ofRing.length) {
        ofRing = Arrays.copyOf(ofRing, 2 * count)
        metresOfRing = Arrays.copyOf(metresOfRing, 2 * count)
      }
      ofRing(count) = i
      metresOfRing(count) = lamps.metres(i)
      count += 1
    }
    Arrays.sort(metresOfRing, 0, count)
    // the farthest that is sure to fit, for the sum over nearer lamps grows with the distance
    metresOfRing(Bisection.searchIndex(0, count)(i => nearer + facesOfRing(count, metresOfRing(i)) <= room))
  }

  /** of those of its lamps that are nearer than `end` */
  private def facesOfRing(count: Int, end: Double): Long = {
    var sum = 0L
    for (i <- FastRange(count)) if (lamps.metres(ofRing(i)) < end) sum += lamps.faces(ofRing(i))
    sum
  }
}


private[light] object LampSizes {
  /** the cosine of 45 degrees: the light of a narrower lamp takes a half of the side */
  private inline val narrow = 0.7072
  /** a size comes back that much farther than it came */
  private inline val slack = 1.1
  private inline val rings = 1024

  /** the power of two that is the nearest to `scale` times `side` from below, at most `most` */
  private def scaledSide(side: Int, scale: Double, most: Int): Int = {
    if (scale == 1) side else Math.clamp(Integer.highestOneBit((side * scale).toInt), ShadowTile.leastSide, most)
  }

  /** @param most of a lamp nearer than 20 m */
  def sideAt(most: Int, metres: Double): Int = {
    var side = most
    var end = 20.0
    while (side > ShadowTile.leastSide && metres >= end) {
      side /= 2
      end *= 2
    }
    side
  }
}

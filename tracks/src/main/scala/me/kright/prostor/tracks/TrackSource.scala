package me.kright.prostor.tracks

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

/** What leaves a track: one wheel, one skid of a sledge. Made by [[GroundTracks.source]]. */
final class TrackSource private[tracks](tracks: GroundTracks) extends AutoCloseable {
  private var piece: TrackPiece | Null = null
  /** of its sections that stay; the one after them goes with the source */
  private var count = 0
  /** the last one that stays */
  private val last = new TrackSection
  /** the one that goes with the source */
  private val end = new TrackSection
  private val here = new TrackSection
  private var isOn = false
  /** [[last]] is where the strip begins, and no way leads to it */
  private var isStart = false
  /** the strip has nothing but its start */
  private var isFirst = false
  /** [[last]] is in the piece before too */
  private var isJoint = false
  private var isClosed = false

  /** where it was without a mark */
  private val rest = new TrackSection
  private var hasRest = false

  /** Once a frame while it is on the ground.
   *
   * @param place    on the ground, in the middle of what touches it
   * @param normal   of the ground there, of any length
   * @param width    across its way, metres: that of a tyre that rolls, up to its length for one that slides aside
   * @param strength 0 for no mark, 1 for the most that its kind has; how it comes from slip and load is the program's */
  def touch(place: Pga3dPoint, normal: Pga3dVector, width: Double, strength: Double): Unit = {
    if (isClosed) throw new IllegalStateException("the source of tracks is closed")
    val length = normal.norm
    val isTrack = width >= 0 && width < 1e3 && strength >= 0 && length > 0 && length < Double.PositiveInfinity && Math.abs(place.x) < 1e6 && Math.abs(place.y) < 1e6 && Math.abs(place.z) < 1e6
    if (!isTrack) refuse(place, normal, width, strength)

    here.put(place, normal, tracks.seconds)
    if (isOn && here.distanceTo(last) > TrackSource.farthest) lift()
    if (strength > 0) {
      if (!isOn) begin()
      go(0.5 * width, Math.min(strength, 1))
    } else {
      if (isOn) finish()
      rest.copyFrom(here)
      hasRest = true
    }
  }

  /** It is in the air, or will be elsewhere at the next [[touch]]: the strip ends here. */
  def lift(): Unit = {
    if (isOn) finish()
    hasRest = false
  }

  /** What it has left stays. */
  override def close(): Unit = {
    lift()
    leave()
    isClosed = true
  }

  /** its piece is taken for another one */
  private[tracks] def lose(): Unit = {
    piece = null
    isOn = false
  }

  private def begin(): Unit = {
    last.copyFrom(if (hasRest && rest.distanceTo(here) < TrackSource.farthestStart) rest else here)
    hasRest = false
    if (piece == null || count + 2 > TrackPiece.sections || end.distanceTo(last) > TrackSource.longestGap) takePiece(isOfStrip = false)
    end.copyFrom(last)
    isOn = true
    isStart = true
    isFirst = true
    isJoint = false
    add()
  }

  private def go(half: Double, strength: Double): Unit = {
    if (here.comeFrom(end) < TrackSource.shortest) return
    val hasTurnedBack = !isFirst && isLong && here.cosineOfWays(end) < TrackSource.sharpest
    if (hasTurnedBack) settle()

    val metres = here.comeFrom(last)
    val isCorner = !isStart && here.cosineOfWays(last) < TrackSource.sharpest
    if (isCorner && metres < TrackSource.leastLength) return

    if (isStart) {
      last.turnTo(here, half)
      write(count - 1, last)
    } else if (isCorner) {
      // it goes on from the same place with an edge of its own
      if (count + 2 > TrackPiece.sections) takePiece(isOfStrip = true)
      last.turnTo(here, half)
      last.takeWay(here)
      add()
    } else if (!isJoint) {
      last.turnBetween(here)
      write(count - 1, last)
    }

    here.turnTo(here, half)
    here.along = last.along + metres / tracks.kind.pictureMetres
    val change = metres / TrackSource.fade
    here.strength = Math.clamp(strength, last.strength - change, last.strength + change)
    end.copyFrom(here)
    write(count, end)
    isFirst = false

    val isBent = !isStart && end.cosineOfWays(last) < TrackSource.straight || end.cosineOfNormals(last) < TrackSource.straight
    if (metres >= TrackSource.longest || (isLong && (isBent || Math.abs(end.strength - last.strength) > TrackSource.mostChange))) settle()
  }

  /** whether what is after [[last]] is long enough to stay */
  private def isLong: Boolean = end.distanceTo(last) >= TrackSource.leastLength

  /** [[end]] stays where it is */
  private def settle(): Unit = {
    last.copyFrom(end)
    isStart = false
    isJoint = false
    count += 1
    if (count == TrackPiece.sections) {
      takePiece(isOfStrip = true)
      add()
      isJoint = true
    }
  }

  private def finish(): Unit = {
    val piece = this.piece
    if (piece != null && !isFirst) {
      val left = piece.fade(TrackSource.fade, after = 0, tracks.seconds)
      val before = tracks.pieceOf(piece.numberBefore)
      if (left < TrackSource.fade && piece.numberBefore != piece.number && before != null) before.fade(TrackSource.fade, left, tracks.seconds)
      // after a joint there may be nothing but the first section
      if (end.distanceTo(last) > 0) count += 1
    }
    isOn = false
  }

  /** @param isOfStrip whether the strip goes on in it */
  private def takePiece(isOfStrip: Boolean): Unit = {
    val before = piece
    val numberBefore = if (before != null) before.number else -1
    leave()
    val taken = tracks.take(this, last)
    if (isOfStrip) taken.numberBefore = numberBefore
    piece = taken
    count = 0
    // the picture goes round, and a float stays exact
    last.along -= Math.floor(last.along)
  }

  private def leave(): Unit = {
    val before = piece
    if (before != null) before.source = null
    piece = null
  }

  /** [[last]] is one more that stays */
  private def add(): Unit = {
    write(count, last)
    count += 1
  }

  private def write(i: Int, section: TrackSection): Unit = piece.nn.write(i, section, tracks.seconds)

  private def refuse(place: Pga3dPoint, normal: Pga3dVector, width: Double, strength: Double): Nothing = {
    throw new IllegalArgumentException(s"a track at $place, its ground along $normal, $width metres wide, of the strength $strength: all have to be finite, and the last two not below 0")
  }
}


private object TrackSource {
  /** metres in one frame: what goes farther was put there */
  private inline val farthest = 10.0
  private inline val farthestStart = 1.0
  /** of nothing within one piece, which makes it larger for whoever looks whether it is seen */
  private inline val longestGap = 12.0
  /** metres of a strip that has no way yet */
  private inline val shortest = 0.03
  // of the way between two sections, metres
  private inline val leastLength = 0.1
  private inline val longest = 0.5
  /** metres from nothing to all */
  private inline val fade = 0.4
  private inline val mostChange = 0.15
  /** cosines of what is a bend, 0.08 radians, and of what is a corner, 60 degrees */
  private inline val straight = 0.9968
  private inline val sharpest = 0.5
}

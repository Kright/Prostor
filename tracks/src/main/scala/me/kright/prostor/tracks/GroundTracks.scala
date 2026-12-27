package me.kright.prostor.tracks

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.scene.Scene

/** Tracks of one kind on the ground of a scene: strips that its sources leave, of which the oldest thin out and go when there is no more room. They are things of the scene, seen by all that
 * sees its markings. For the thread that changes the scene; closed before it.
 *
 * @param metres of strips, all sources together; in bends and in short strokes a part of it. All memory is taken at once, about 170 bytes a metre on the card */
final class GroundTracks(scene: Scene, val kind: TrackKind, metres: Double = 4000) extends AutoCloseable {
  if (!(metres >= 1 && metres <= 1e6)) throw new IllegalArgumentException(s"tracks of $metres metres: 1 to a million")
  private val scope = new CloseableScope
  /** taken in turn */
  private[tracks] val pieces: Array[TrackPiece] = scope.closeOnFailure {
    Array.fill(Math.max(Math.ceil(metres / GroundTracks.metresOfPiece).toInt, GroundTracks.leastPieces))(scope(new TrackPiece(scene, kind)))
  }
  /** how many were taken so far */
  private var taken = 0L
  private var nextToThin = 0
  /** since it was made, by [[advance]] */
  private[tracks] var seconds = 0.0

  /** One for each wheel, for as long as there is the wheel. */
  def source(): TrackSource = new TrackSource(this)

  /** Once a frame, after the sources and before the draw: what they have left is seen from here on, and the old ones fade. */
  def advance(seconds: Double): Unit = {
    this.seconds += seconds
    var thinned = 0
    var looked = 0
    while (looked < pieces.length && thinned < GroundTracks.mostThinned) {
      val piece = pieces(nextToThin)
      if (piece.thin(shareOf(piece.numberBefore), shareOf(piece.number), this.seconds)) thinned += 1
      nextToThin = (nextToThin + 1) % pieces.length
      looked += 1
    }
    for (i <- FastRange(pieces.length)) pieces(i).send()
  }

  /** The ground is clean, and the sources go on. */
  def clear(): Unit = for (i <- FastRange(pieces.length)) free(pieces(i))

  override def close(): Unit = scope.close()

  /** the one that was taken the longest ago */
  private[tracks] def take(by: TrackSource, near: TrackSection): TrackPiece = {
    val piece = pieces((taken % pieces.length).toInt)
    free(piece)
    piece.number = taken
    piece.numberBefore = taken
    taken += 1
    piece.begin(by, near, seconds)
    piece
  }

  /** null if it was taken again */
  private[tracks] def pieceOf(number: Long): TrackPiece | Null = {
    val piece = pieces(Math.floorMod(number, pieces.length))
    if (piece.number == number) piece else null
  }

  private def free(piece: TrackPiece): Unit = {
    val source = piece.source
    if (source != null) source.lose()
    piece.source = null
    piece.hide()
  }

  /** what is left of the piece of this number: nothing when it is the next to be taken */
  private def shareOf(number: Long): Double =
    Math.clamp((number + pieces.length - taken) / (GroundTracks.shareOfOld * pieces.length), 0.0, 1.0)
}


private object GroundTracks {
  /** of a straight strip */
  private inline val metresOfPiece = 0.5 * (TrackPiece.sections - 1)
  private inline val leastPieces = 4
  /** of the pieces, those that thin out */
  private inline val shareOfOld = 0.2
  /** a frame */
  private inline val mostThinned = 8
}

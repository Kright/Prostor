package me.kright.prostor.tracks

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}

/** The vertices of tracks, in the world. */
object TestTrack {
  val up: Pga3dVector = Pga3dVector(0, 1, 0)

  /** what a source leaves on a way of so many metres */
  def slide(tracks: GroundTracks, source: TrackSource, metres: Double, step: Double, width: Double = 0.2, strength: Double => Double = _ => 1)(at: Double => Pga3dPoint): Unit = {
    for (i <- 0 to Math.round(metres / step).toInt) {
      source.touch(at(i * step), up, width, strength(i * step))
      tracks.advance(0)
    }
  }

  def straight(way: Double): Pga3dPoint = Pga3dPoint(0, 0, way)

  def bend(radius: Double)(way: Double): Pga3dPoint = Pga3dPoint(radius * Math.cos(way / radius), 0, radius * Math.sin(way / radius))

  def shown(tracks: GroundTracks): Seq[TrackPiece] = tracks.pieces.toSeq.filter(_.isShown)

  /** edges of the sections in their order: the left and the right one, with the opacity there */
  def edges(piece: TrackPiece): IndexedSeq[TrackEdge] = {
    val origin = piece.live.node.inWorld().pose.origin
    val positions = piece.live.positions
    for (i <- 0 until TrackPiece.sections) yield {
      TrackEdge(origin + positions(2 * i).toVectorUnsafe, origin + positions(2 * i + 1).toVectorUnsafe, along = piece.live.surface.v(2 * i), opacity = piece.live.colors.nn.alpha(2 * i))
    }
  }
}


final case class TrackEdge(left: Pga3dPoint, right: Pga3dPoint, along: Double, opacity: Double) derives CanEqual {
  def middle: Pga3dPoint = Pga3dPoint((left.x + right.x) / 2, (left.y + right.y) / 2, (left.z + right.z) / 2)

  def width: Double = (left - right).norm
}

package me.kright.prostor.scenery.green

import me.kright.prostor.importer.ModelSource

/** A part of a rake with an axle or a bogie at each end.
 *
 * @param front metres from its middle to the first of them, `back` to the last, which is negative */
final case class RakePiece(source: ModelSource, length: Double, front: Double, back: Double) derives CanEqual


object RakePiece {
  def of(shape: CarShape): RakePiece = RakePiece(shape.driven, shape.length, front = shape.axles.last, back = shape.axles(0))

  def of(shape: WagonShape): RakePiece = RakePiece(shape.driven, shape.length, front = shape.bogie, back = -shape.bogie)
}

package me.kright.prostor.scenery.green

import scala.collection.immutable.ArraySeq

/** What hangs together on rails, from the first piece to the last.
 *
 * @param between metres from piece to piece */
final class RakeShape(val pieces: ArraySeq[RakePiece], between: Double) {
  /** metres from the middle of the first piece back to that of each */
  val middles: Array[Double] = pieces.indices.iterator.scanLeft(0.0)((metres, i) => if (i == 0) 0 else metres + (pieces(i - 1).length + pieces(i).length) / 2 + between).drop(1).toArray
  val length: Double = pieces(0).length / 2 + middles.last + pieces.last.length / 2
}


object RakeShape {
  import WagonShape.*

  val tram: RakeShape = new RakeShape(ArraySeq(CarShape.TramHead, CarShape.TramMiddle, CarShape.TramTail).map(RakePiece.of), between = 0.3)
  /** those that go on main lines */
  val trains: ArraySeq[RakeShape] = ArraySeq(
    ArraySeq(SuburbHead, SuburbMiddle, SuburbMiddle, SuburbMiddle, SuburbTail),
    Engine +: ArraySeq.fill(6)(Coach),
    ArraySeq(SuburbHead, SuburbMiddle, SuburbTail),
    Engine +: ArraySeq(Tanker, Tanker, Tanker, Tanker, Box, Box, Open, Open, Open, Containers, Containers)).map(wagons => new RakeShape(wagons.map(RakePiece.of), between = 0.0))
}

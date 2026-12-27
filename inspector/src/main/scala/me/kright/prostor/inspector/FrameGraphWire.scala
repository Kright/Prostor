package me.kright.prostor.inspector

import scala.collection.mutable.ArrayBuffer

/** From a card to all that read it: straight into the next column, or up to a lane above the cards, along it and down. */
private[inspector] final class FrameGraphWire(val from: FrameGraphCard) {
  /** from left to right */
  val ends = ArrayBuffer[(card: FrameGraphCard, port: FrameGraphPort)]()
  /** the number of the lane, 0 for the lowest; -1 for none */
  var lane = -1
  /** in heights of a letter: where it leaves the column, and the lane */
  var x, laneY = 0f

  def last: Int = ends.last.card.column

  def isFar(card: FrameGraphCard): Boolean = card.column > from.column + 1

  /** each from a point to a point, along an axis */
  def linesTo(card: FrameGraphCard, port: FrameGraphPort)(draw: (Float, Float, Float, Float) => Unit): Unit = {
    val fromY = from.y + FrameGraphCard.titleHeight / 2
    draw(from.x + FrameGraphCard.width, fromY, x, fromY)
    if (isFar(card)) {
      draw(x, fromY, x, laneY)
      draw(x, laneY, port.wireX, laneY)
      draw(port.wireX, laneY, port.wireX, port.y)
      draw(port.wireX, port.y, card.x, port.y)
    } else {
      draw(x, fromY, x, port.y)
      draw(x, port.y, card.x, port.y)
    }
  }
}

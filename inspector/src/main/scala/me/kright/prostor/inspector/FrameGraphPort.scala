package me.kright.prostor.inspector

/** a line of a pass: what it reads of one card
 *
 * @param isContinued the pass draws over it
 * @param isMaybe     a shader writes into it, and whether it reads it nobody tells */
private[inspector] final class FrameGraphPort(val from: FrameGraphCard, val isContinued: Boolean, val isMaybe: Boolean) {
  /** in heights of a letter */
  var y = 0f
  /** where the wire comes down to it */
  var wireX = 0f
}

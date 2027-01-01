package me.kright.prostor.acoustics

import me.kright.prostor.sound.SoundBlock

/** A place in the world whose echoes are known, and the sum of what sounds there; it goes with the loudest of its sounds. The mixer's, but for what is shared. */
private[acoustics] final class EchoPlace {
  /** as heard a metre away */
  val input: Array[Float] = new Array[Float](SoundBlock.frames)
  var isUsed = false
  var x, y, z = 0.0
  /** that its leader has come through the air already */
  var metres = 0.0
  /** the way it goes with, and when that was heard last */
  var leader = -1
  var ledIn = 0L
  /** of the leader at the ears */
  var power = 0.0
  /** 0 until its echoes are known */
  var gate = 0.0
  /** they are not for the listener who is now */
  var isCut = false
  /** an image of it is still heard */
  var isMirrored = false
  /** blocks since somebody sounded here */
  var quiet = 0

  /** one more each time the rays shall hurry */
  var wanted = 0L
  /** the first answer that fits */
  var needed = 0L
  /** `wanted`, or 0 if it is not used, and x, y, z */
  val asked: SharedNumbers = new SharedNumbers(4)
  /** the last `wanted` whose answer lies ready */
  @volatile var traced = 0L

  /** nothing is known of it yet */
  def begin(): Unit = {
    isUsed = true
    isCut = false
    leader = -1
    gate = 0
    quiet = 0
    power = 0
    wanted += 1
    needed = wanted
  }
}

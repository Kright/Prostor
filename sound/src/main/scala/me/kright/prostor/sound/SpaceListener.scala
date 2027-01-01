package me.kright.prostor.sound

/** Who hears, as a block ends, and where the place around them answers. */
final class SpaceListener {
  /** metres, in the world */
  var x, y, z = 0.0
  /** a rotor, near enough of length 1, that turns the axes of the head into the world */
  var s = 1.0
  var xy, xz, yz = 0.0
  /** another view or another world since the last block: nothing rings on */
  var isCut = false
  /** what all that has a place is multiplied with as the block begins, and as it ends: it fades in a pause */
  var from, to = 0.0
  /** It goes into a file and not to a card: a space may take its time, and has to be the same from run to run. */
  var isRecorded = false
  /** the bus [[SoundWorld.echoBus]] */
  var left, right: Array[Float] = Array.emptyFloatArray
}

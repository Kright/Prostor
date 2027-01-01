package me.kright.prostor.sound

/** What a [[SoundSpace]] gets of one sound: it is as loud as its distance leaves it and dull by its air. */
final class SpaceBlock(val listener: SpaceListener = new SpaceListener) {
  /** 0 until [[SpaceBlock.ways]]: a sound keeps it while it is heard, so a space may remember something for each */
  var way = 0
  /** A space may tell it how much gets past the walls: [[SoundSource.passing]]. Its other fields are the loop's and change while a block is made. */
  var source: SoundSource | Null = null
  /** a new sound on this way, or one that has jumped: nothing remembered holds */
  var isFirst = false
  /** may be written over */
  val samples: Array[Float] = new Array[Float](SoundBlock.frames)
  /** What walls get of it: the same as `samples`, but of a thing with a [[Directivity]] what goes to all sides on the mean, for what is quiet here may be loud at a wall. Not to be written over. */
  var around: Array[Float] = samples
  /** what walls get `around` multiplied with: [[SoundSource.echoDb]] */
  var echoGain = 1.0
  /** where it comes from as the block begins, one long, in the axes of the head: x to the left, y up, z ahead */
  var fromX, fromY, fromZ = 0.0
  /** and as it ends */
  var toX, toY, toZ = 0.0
  /** 0 for a point far away, 1 in the middle of the source, which is all around */
  var fromAround, toAround = 0.0
  /** from the head to it as the block ends; from the middle of the source, however large it is */
  var metres = 0.0
  /** metres, in the world: where it was when it sent what is heard */
  var x, y, z = 0.0
  /** as of [[SoundSource.radius]] */
  var radius = 0.0
  /** as of [[SoundSource.isCarried]] */
  var isCarried = false
  /** how much of it its buses let through up to `outside` or `master`, for what a place answers does not pass them; those that it does pass, from [[SoundWorld.echoBus]] on, are left out */
  var busGain = 1.0
  /** the bus of the sound */
  var left, right: Array[Float] = samples
}


object SpaceBlock {
  /** two for each sound, for one that jumps is heard from both places for 20 ms */
  inline val ways = 128
  /** 11 ms: a space may be late and ring for so long, and what is longer is cut */
  inline val ringBlocks = 2
}

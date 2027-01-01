package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.*

import scala.collection.immutable.ArraySeq

/** All that the loop tells the mixer in a frame. A slot is taken for a run: a number that is 0 before the first. */
private[sound] final class SoundTable {
  /** 0 before the first */
  var frame = 0L
  /** when the places are true, by [[SoundTables.now]] */
  var time = 0.0
  var isPaused = false
  /** how often the view or the world has been another at once */
  var cuts = 0
  /** x, y, z and s, xy, xz, yz of the head, then the change of each a second */
  val head: Array[Double] = new Array[Double](14)
  var air: AirTable = SoundTable.usualAir
  var space: SoundSpace = TwoSpeakers
  /** of a pressure: the peak of a tone of `fullScaleDb` fills the output */
  var fullScale = 1.0

  val voiceRuns: Array[Int] = new Array[Int](SoundTable.sources)
  val voices: Array[PlayingVoice | Null] = new Array[PlayingVoice | Null](SoundTable.sources)
  /** samples it had sounded when the run began */
  val voiceAges: Array[Long] = new Array[Long](SoundTable.sources)
  val controls: Array[Array[Double]] = Array.fill(SoundTable.sources)(Array.emptyDoubleArray)

  val sources: Array[SoundSource | Null] = new Array[SoundSource | Null](SoundTable.sources)
  val sourceRuns: Array[Int] = new Array[Int](SoundTable.sources)
  val sourceVoices: Array[Int] = new Array[Int](SoundTable.sources)
  val sourceOutputs: Array[Int] = new Array[Int](SoundTable.sources)
  val sourceBuses: Array[Int] = new Array[Int](SoundTable.sources)
  val sourceJumps: Array[Int] = new Array[Int](SoundTable.sources)
  val isCarried: Array[Boolean] = new Array[Boolean](SoundTable.sources)
  val isLeaving: Array[Boolean] = new Array[Boolean](SoundTable.sources)
  val rings: Array[DelayRing | Null] = new Array[DelayRing | Null](SoundTable.sources)
  /** [[SoundTable.places]] numbers each: x, y, z, their change a second, gain, radius, reach */
  val places: Array[Double] = new Array[Double](SoundTable.sources * SoundTable.places)

  val echoGains: Array[Double] = new Array[Double](SoundTable.sources)
  val directivities: Array[Directivity] = Array.fill(SoundTable.sources)(Directivity.none)
  /** [[SoundTable.aheads]] numbers each: x, y, z of the side that is loud, and their change a second */
  val aheads: Array[Double] = new Array[Double](SoundTable.sources * SoundTable.aheads)

  val flatRuns: Array[Int] = new Array[Int](SoundTable.flats)
  val flats: Array[FlatSound | Null] = new Array[FlatSound | Null](SoundTable.flats)
  /** samples it had sounded when the run began */
  val flatAges: Array[Long] = new Array[Long](SoundTable.flats)
  val flatGains: Array[Double] = new Array[Double](SoundTable.flats)
  val isFlatLeaving: Array[Boolean] = new Array[Boolean](SoundTable.flats)
  val isFlatHeld: Array[Boolean] = new Array[Boolean](SoundTable.flats)

  val flatBuses: Array[Int] = new Array[Int](SoundTable.flats)

  /** its index */
  var echoBus: Int = PlacedSounds.outside
  /** 0 where there is none */
  val busRuns: Array[Int] = new Array[Int](SoundBus.most)
  val busParents: Array[Int] = new Array[Int](SoundBus.most)
  val busGains: Array[Double] = new Array[Double](SoundBus.most)
  val busEffects: Array[ArraySeq[SoundEffect]] = Array.fill(SoundBus.most)(ArraySeq.empty)
  val isBusClosed: Array[Boolean] = new Array[Boolean](SoundBus.most)
}


private[sound] object SoundTable {
  /** 48 that are heard and 16 that fade */
  inline val sources = 64
  inline val flats = 32
  inline val places = 9
  inline val aheads = 6

  val usualAir: AirTable = new AirTable(SoundAir())
}

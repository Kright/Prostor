package me.kright.prostor.voices

import me.kright.prostor.sound.{SoundBlock, SoundRecording, SoundVoice}

/** What comes out of a voice, a metre away, without a world around it. */
object VoiceLab {
  /** half a second longer than told, in which it settles and which is left out
   *
   * @param set the time from the first sample that is kept, before each block
   * @return by output */
  def play(voice: SoundVoice, seconds: Double)(set: Double => Unit): Array[Array[Float]] = {
    val settling = SoundBlock.rate / 2 / SoundBlock.frames
    val block = new SoundBlock(voice.controls, voice.outputs)
    val samples = Array.fill(voice.outputs)(Array.newBuilder[Float])
    def told(i: Int): Unit = {
      set((i - settling) * SoundBlock.seconds)
      voice.write(block.to)
    }

    told(0)
    for (i <- 0 until settling + (seconds / SoundBlock.seconds).round.toInt) {
      Array.copy(block.to, 0, block.from, 0, block.to.length)
      told(i)
      block.pascals.foreach(java.util.Arrays.fill(_, 0f))
      voice.render(block)
      if (i >= settling) for (k <- samples.indices) samples(k) ++= block.pascals(k)
    }
    samples.map(_.result())
  }

  def engine(sound: EngineSound, rpm: Double, load: Double, seconds: Double = 2, seed: Long = 0): Array[Array[Float]] = {
    val voice = new EngineVoice(sound, seed)
    play(voice, seconds) { _ =>
      voice.rpm = rpm
      voice.throttle = load
      voice.load = load
    }
  }

  def tyre(sound: TyreSound, rolling: Double = 0, slip: Double = 0, road: RoadSound = RoadSound.asphalt, load: Double = 1, tone: Double = 1): Array[Float] = {
    val voice = new TyreVoice(sound, seed = 1)
    voice.rolling = rolling
    voice.slip = slip
    voice.road = road
    voice.load = load
    voice.tone = tone
    play(voice, seconds = 3)(_ => ()).head
  }

  def db(pascals: Double): Double = 20 * Math.log10(pascals / 20e-6)

  def levelDb(samples: Array[Float]): Double = db(Math.sqrt(samples.map(it => it.toDouble * it).sum / samples.length))

  def bandDb(samples: Array[Float], low: Double, high: Double): Double = new SoundRecording(samples, samples).bandDb(low, high) + db(1)

  def octaveDb(samples: Array[Float], hertz: Double): Double = bandDb(samples, hertz / Math.sqrt(2), hertz * Math.sqrt(2))

  /** the level of a tone in it */
  def toneDb(samples: Array[Float], hertz: Double): Double = {
    val n = samples.length
    def share(wave: Double => Double): Double = samples.indices.map(i => samples(i) * wave(2 * Math.PI * hertz * i / SoundBlock.rate) * (1 - Math.cos(2 * Math.PI * i / n))).sum * 2 / n
    db(Math.hypot(share(Math.sin), share(Math.cos)) / Math.sqrt(2))
  }

  /** the sharpest corner of the wave in each hundredth of a second */
  def corners(samples: Array[Float]): Array[Double] =
    samples.sliding(3).map(it => Math.abs(it(0).toDouble - 2 * it(1) + it(2))).grouped(SoundBlock.rate / 100).map(_.max).toArray

  /** how unlike two rounds of a shaft are, 0 for the same again and again */
  def unlikeness(samples: Array[Float], round: Double): Double = {
    val late = (round * SoundBlock.rate).round.toInt
    val (a, b) = (samples.dropRight(late), samples.drop(late))
    Math.sqrt(a.indices.map(i => Math.pow(a(i) - b(i), 2)).sum / a.map(it => it.toDouble * it).sum / 2)
  }
}

package me.kright.prostor.acoustics

import me.kright.prostor.sound.{SoundBlock, SpaceBlock}

/** How a place rings on after the responses of the rays end: eight delays that feed each other and lose what walls and air take. The mixer's, one for the sounds of all places, for a tail is of where
 * the listener is. How much of each sound comes into it, and how loud it comes out, [[Enclosure]] tells.
 *
 * @param places  of [[Echoes]]
 * @param samples of a response */
private[acoustics] final class EchoTail(places: Array[EchoPlace], samples: Int) {
  private val until = samples - EchoTail.crossfade
  private val waiting = places.map(_ => new SoundDelay(until))
  private val entrances = places.map(_ => new BandGains)
  private val spreading = EchoTail.spreading.map(_.map(new SoundDelay(_)))
  private val loops = EchoTail.lengths.map(new SoundDelay(_))
  private val losses = EchoTail.lengths.map(_ => new BandGains)
  private val exits = Array.fill(PhononEcho.directions)(new BandGains)
  private val sum, heard = new Array[Float](SoundBlock.frames)
  private val lanes, back = Array.fill(EchoTail.width)(new Array[Float](SoundBlock.frames))

  /** as [[Enclosure.tail]] */
  private val gliding = new GlidingNumbers(Enclosure.tailNumbers(places.length), EchoTail.following)
  private val now = gliding.now
  private var gate = 0.0
  /** Pa² by samples, of what goes round */
  private var energy = 0.0

  /** another sound has this place */
  def begin(place: Int): Unit = {
    waiting(place).clear()
    entrances(place).clear()
  }

  def follow(told: Array[Double]): Unit = gliding.follow(told)

  /** before the sounds of the places are taken away
   *
   * @param isKnown false after a cut, until the rays are back
   * @return whether it rings */
  def addTo(answers: Array[SpaceBlock], isKnown: Boolean): Boolean = {
    java.util.Arrays.fill(sum, 0f)
    var isFed = false
    var i = 0
    while (i < places.length) {
      if (places(i).isUsed) {
        waiting(i).write(places(i).input)
        waiting(i).read(until, heard)
        val shares = Enclosure.shares + PhononSimulator.bands * i
        entrances(i).addTo(sum, heard, now(shares), now(shares + 1), now(shares + 2))
        isFed = true
      }
      i += 1
    }
    if (isFed) energy += squares(sum)
    val gain = Math.max(now(Enclosure.gains), now(Enclosure.gains + 1))
    if (energy * gain * gain < EchoTail.silent) {
      if (energy > 0) empty()
      gate = if (isKnown) 1 else 0
      return false
    }

    spread()
    goRound()
    gate = if (isKnown) Math.min(1.0, gate + Echoes.fadeStep) else Math.max(0.0, gate - Echoes.fadeStep)
    i = 0
    while (i < exits.length) {
      EchoTail.add(lanes(i), lanes(i + exits.length))
      exits(i).addTo(answers(i).samples, lanes(i), now(Enclosure.gains) * gate, now(Enclosure.gains + 1) * gate, now(Enclosure.gains + 2) * gate)
      i += 1
    }
    energy *= Math.exp(-Math.min(now(Enclosure.rates), now(Enclosure.rates + 1)) * SoundBlock.seconds)
    if (gate == 0) {
      // of where the listener was
      empty()
      i = 0
      while (i < places.length) {
        begin(i)
        i += 1
      }
      gliding.forget()
    }
    true
  }

  /** what follows a blow is dense at once, and comes as evenly as the loops give it back later */
  private def spread(): Unit = {
    var lane = 0
    while (lane < EchoTail.width) {
      System.arraycopy(sum, 0, lanes(lane), 0, SoundBlock.frames)
      lane += 1
    }
    var step = 0
    while (step < spreading.length) {
      lane = 0
      while (lane < EchoTail.width) {
        spreading(step)(lane).write(lanes(lane))
        spreading(step)(lane).read(EchoTail.spreading(step)(lane), lanes(lane))
        lane += 1
      }
      EchoTail.mix(lanes)
      step += 1
    }
  }

  private def goRound(): Unit = {
    var lane = 0
    while (lane < EchoTail.width) {
      loops(lane).readAhead(EchoTail.lengths(lane), heard)
      java.util.Arrays.fill(back(lane), 0f)
      // of the pressure, half the rate of the energy
      val seconds = EchoTail.lengths(lane) / 2.0 / SoundBlock.rate
      losses(lane).addTo(back(lane), heard, kept(0, seconds), kept(1, seconds), kept(2, seconds))
      lane += 1
    }
    EchoTail.mix(back)
    lane = 0
    while (lane < EchoTail.width) {
      val (out, in) = (lanes(lane), back(lane))
      var i = 0
      while (i < SoundBlock.frames) {
        out(i) = out(i) * EchoTail.share + in(i)
        i += 1
      }
      loops(lane).write(out)
      lane += 1
    }
  }

  private def kept(band: Int, seconds: Double): Double = Math.exp(-now(Enclosure.rates + band) * seconds)

  private def squares(samples: Array[Float]): Double = {
    var all = 0f
    var i = 0
    while (i < samples.length) {
      all += samples(i) * samples(i)
      i += 1
    }
    all
  }

  private def empty(): Unit = {
    energy = 0
    spreading.foreach(_.foreach(_.clear()))
    loops.foreach(_.clear())
    losses.foreach(_.clear())
    exits.foreach(_.clear())
  }
}


private[acoustics] object EchoTail {
  /** of the network: loops, and lanes that lead into them */
  private inline val width = 8
  /** 40 ms, in which the last of a response goes and the tail comes: the reconstructor of the library has the same */
  inline val crossfade = 1920
  /** of a block: 50 ms to another place, and the rays make a mean of some runs already */
  private inline val following = 0.1
  /** Pa² by samples, some −30 dB for a tenth of a second */
  private inline val silent = 1e-9
  private val share = Math.sqrt(1.0 / width).toFloat

  /** samples, primes: 0.57 s in all, so 0.6 tones to a hertz */
  private val lengths = Array(2053, 2411, 2819, 3163, 3583, 4019, 4451, 4933)
  /** Samples of four steps, to 75, 10, 20 and 20 ms: the first fills the time until the loops give back, the others make it dense. */
  private val spreading = Array(
    Array(2003, 1103, 293, 3407, 631, 2473, 1571, 3023),
    Array(73, 409, 181, 307, 13, 461, 139, 251),
    Array(797, 71, 491, 941, 173, 643, 311, 557),
    Array(379, 887, 101, 601, 709, 31, 229, 499))

  /** energy a second of all that comes out, for each second of what goes in, as long as nothing is lost: each round all of it passes the outputs once */
  val power: Double = width.toDouble * SoundBlock.rate / lengths.sum
  /** Seconds after the response has ended: what goes in is as loud as it was then, for while it is spread it loses nothing. */
  val lateness: Double = (spreading.map(_.sum).sum.toDouble / width - crossfade) / SoundBlock.rate

  /** Hadamard's: each gets all with one sign or the other, and no energy is lost */
  private def mix(lanes: Array[Array[Float]]): Unit = {
    var half = width / 2
    while (half > 0) {
      var i = 0
      while (i < width) {
        if ((i & half) == 0) butterfly(lanes(i), lanes(i + half))
        i += 1
      }
      half /= 2
    }
  }

  private def add(sum: Array[Float], other: Array[Float]): Unit = {
    var i = 0
    while (i < SoundBlock.frames) {
      sum(i) += other(i)
      i += 1
    }
  }

  private def butterfly(a: Array[Float], b: Array[Float]): Unit = {
    val root = Math.sqrt(0.5).toFloat
    var i = 0
    while (i < SoundBlock.frames) {
      val (one, other) = (a(i), b(i))
      a(i) = (one + other) * root
      b(i) = (one - other) * root
      i += 1
    }
  }
}

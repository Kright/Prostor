package me.kright.prostor.acoustics

import me.kright.prostor.sound.mixing.Samples
import me.kright.prostor.sound.{Silencer, SoundBlock, SpaceListener}

/** The low tones of a closed place, 20 to 125 Hz: waves as long as itself, of which rays know nothing. A box as large as what flies in the place, [[Enclosure]] tells it, has them where its walls want,
 * and a sound wakes each by where it stands and is heard by where the ear is. In a tube, whose ends are farther than such a wave gets, those across it are left. The mixer's.
 *
 * A source with the pressure 1 a metre away makes 4πc² ε a(source) a(ear) / (V (ω₀² − ω² + iωλ)) of each: a a cosine along each side, ε 2 for each of these, V the volume, λ the rate at which
 * the energy dies. */
private[acoustics] final class Hum(places: Array[EchoPlace]) {
  import Hum.*
  import PhononSimulator.speed

  private val dampers = places.map(_ => new Silencer(highest))
  private val inputs = places.map(_ => new Array[Double](steps))
  private val sum = new Array[Double](steps)
  private val smoother = new Silencer(2 * highest)
  private val out = new Array[Float](SoundBlock.frames)
  private var last = 0.0

  private val gliding = new GlidingNumbers(numbers, following)
  private val now = gliding.now
  private var gate = 0.0
  private var isEmpty = true

  private val real, imaginary, heard = new Array[Double](tones.length)
  private val sent = places.map(_ => new Array[Double](tones.length))
  /** of the half waves of each side: up, along, across */
  private val ear = new Array[Double](3 * waves)
  private val sources = places.map(_ => new Array[Double](3 * waves))

  /** @param told as [[Enclosure.room]] */
  def follow(told: Array[Double]): Unit = gliding.follow(told)

  /** before the sounds of the places are taken away
   *
   * @param isKnown false after a cut, until the rays are back
   * @return whether anything is heard */
  def addTo(listener: SpaceListener, isKnown: Boolean): Boolean = {
    if (isEmpty && now(closure) < 1e-3) {
      gate = if (isKnown) 1 else 0
      return false
    }
    isEmpty = false
    java.util.Arrays.fill(sum, 0.0)
    standIn(ear, listener.x, listener.y, listener.z): Unit
    var i = 0
    while (i < places.length) {
      if (places(i).isUsed) listen(i)
      i += 1
    }
    i = 0
    while (i < tones.length) {
      ring(i)
      i += 1
    }

    val from = gate
    gate = if (isKnown) Math.min(1.0, from + Echoes.fadeStep) else Math.max(0.0, from - Echoes.fadeStep)
    smooth()
    // to both ears alike, as what is all around: such waves do not notice a head
    val halfPower = Math.sqrt(0.5)
    Samples.addTo(listener.left, out, from * listener.from * halfPower, gate * listener.to * halfPower)
    Samples.addTo(listener.right, out, from * listener.from * halfPower, gate * listener.to * halfPower)
    if (gate == 0 || (now(closure) < 1e-3 && Samples.peak(out) < silent)) empty()
    true
  }

  private def listen(place: Int): Unit = {
    val (input, few, damper) = (places(place).input, inputs(place), dampers(place))
    var i = 0
    while (i < SoundBlock.frames) {
      val dull = damper.next(input(i))
      if (i % apart == apart - 1) few(i / apart) = dull
      i += 1
    }
    // what stands before the tunnel wakes nothing in it
    val outside = standIn(sources(place), places(place).x, places(place).y, places(place).z)
    sources(place)(0) = Math.max(0.0, 1 - outside / reach)
  }

  /** @param cosines gets those of a place in the box
   * @return metres that it stands outside */
  private def standIn(cosines: Array[Double], atX: Double, atY: Double, atZ: Double): Double = {
    val (dx, dz) = (atX - now(x), atZ - now(z))
    val (cos, sin) = (Math.cos(now(turn)), Math.sin(now(turn)))
    val up = halfWaves(cosines, 0, atY - now(y), now(height))
    val along = halfWaves(cosines, waves, dx * cos + dz * sin, now(length))
    val across = halfWaves(cosines, 2 * waves, dz * cos - dx * sin, now(width))
    Math.max(up, Math.max(along, across))
  }

  private def halfWaves(cosines: Array[Double], at: Int, fromMiddle: Double, side: Double): Double = {
    val share = if (side > 0) Math.clamp(fromMiddle / side + 0.5, 0.0, 1.0) else 0.5
    val one = Math.cos(Math.PI * share)
    cosines(at) = 1
    cosines(at + 1) = one
    cosines(at + 2) = 2 * one * one - 1
    cosines(at + 3) = one * (4 * one * one - 3)
    Math.max(0.0, Math.abs(fromMiddle) - side / 2)
  }

  /** a tone goes on for a block, by what each place sends into it */
  private def ring(tone: Int): Unit = {
    val (up, along, across) = (tones(tone)(0), tones(tone)(1), tones(tone)(2))
    val (ky, ka, kb) = (up / Math.max(now(height), 1), along / Math.max(now(length), 1), across / Math.max(now(width), 1))
    val hertz = speed / 2 * Math.sqrt(ky * ky + ka * ka + kb * kb)
    val inBand = Math.clamp((hertz - lowest) / (lowest * 0.3), 0.0, 1.0) * Math.clamp((highest - hertz) / (highest * 0.2), 0.0, 1.0)
    if (inBand == 0 && heard(tone) == 0) {
      real(tone) = 0
      imaginary(tone) = 0
      return
    }

    val omega = 2 * Math.PI * hertz
    val swings = (if (up > 0) 2 else 1) * (if (along > 0) 2 else 1) * (if (across > 0) 2 else 1)
    // half the way that a wave gets before it has died, there and back
    val far = 2 * speed / Math.sqrt(now(rate) * omega)
    val volume = Math.min(now(height), far) * Math.min(now(length), far) * Math.min(now(width), far)
    val strength = 4 * Math.PI * speed * speed * swings / (volume * omega)
    // small rooms lose their lowest tones through doors and thin walls that nobody has told of
    val dying = Math.max(now(rate), strength / loudest) + (1 - now(closure)) * leaving
    // where many tones share a place in the band there is no single one, and the echoes have what they are together
    val together = 4 * Math.PI * volume * hertz * hertz / (speed * speed * speed) * dying / 4
    val reached = reaches(up, now(height), far) * reaches(along, now(length), far) * reaches(across, now(width), far)
    val before = heard(tone)
    val after = strength * inBand * reached / (1 + together) * ear(up) * ear(waves + along) * ear(2 * waves + across)
    heard(tone) = after

    val dt = apart.toDouble / SoundBlock.rate
    val fading = Math.exp(-dying / 2 * dt)
    val (turnReal, turnImaginary) = (fading * Math.cos(omega * dt), fading * Math.sin(omega * dt))
    var (re, im) = (real(tone), imaginary(tone))
    var i = 0
    while (i < steps) {
      val part = (i + 1.0) / steps
      var in = 0.0
      var place = 0
      while (place < places.length) {
        if (places(place).isUsed) {
          val source = sources(place)
          val to = now(closure) * source(0) * (if (up > 0) source(up) else 1) * source(waves + along) * source(2 * waves + across)
          in += inputs(place)(i) * (sent(place)(tone) + (to - sent(place)(tone)) * part)
          if (i == steps - 1) sent(place)(tone) = to
        }
        place += 1
      }
      val next = re * turnReal - im * turnImaginary + in * dt
      im = re * turnImaginary + im * turnReal
      re = next
      sum(i) += im * (before + (after - before) * part)
      i += 1
    }
    real(tone) = Samples.orSilence(re)
    imaginary(tone) = Samples.orSilence(im)
  }

  /** whether a side is short enough for a wave to stand between its walls */
  private def reaches(halfWaves: Int, side: Double, far: Double): Double = if (halfWaves == 0) 1 else Math.clamp(2 - 2 * side / far, 0.0, 1.0)

  private def smooth(): Unit = {
    var i = 0
    while (i < steps) {
      var j = 0
      while (j < apart) {
        out(i * apart + j) = smoother.next(last + (sum(i) - last) * (j + 1) / apart).toFloat
        j += 1
      }
      last = sum(i)
      i += 1
    }
  }

  private def empty(): Unit = {
    isEmpty = true
    if (gate == 0) gliding.forget()
    java.util.Arrays.fill(real, 0.0)
    java.util.Arrays.fill(imaginary, 0.0)
    java.util.Arrays.fill(heard, 0.0)
    last = 0
  }
}


private[acoustics] object Hum {
  /** what is told of a place: 1 for a closed one and 0 for a street, the rate at which its low sound dies, its middle, and its sides: along the axis that is `turn` from x to z, across it, and up */
  inline val closure = 0
  inline val rate = 1
  inline val x = 2
  inline val y = 3
  inline val z = 4
  inline val turn = 5
  inline val length = 6
  inline val width = 7
  inline val height = 8
  inline val numbers = 9

  private inline val lowest = 20.0
  private inline val highest = 125.0
  /** a sample of so many is enough for such tones */
  private inline val apart = 8
  private inline val steps = 32
  /** of a block: 100 ms */
  private inline val following = 0.05
  /** 18 dB over the sound a metre away, at the peak of a tone */
  private inline val loudest = 8.0
  /** a second, in the open: what is left is gone in half of one */
  private inline val leaving = 25.0
  /** metres outside the box from which a sound wakes nothing any more */
  private inline val reach = 5.0
  /** Pa */
  private inline val silent = 1e-6
  /** half waves along a side, none told in */
  private inline val waves = 4
  /** up, along, across */
  private val tones = (for (up <- 0 until 3; along <- 0 until waves; across <- 0 until waves if up + along + across > 0) yield Array(up, along, across)).toArray
}

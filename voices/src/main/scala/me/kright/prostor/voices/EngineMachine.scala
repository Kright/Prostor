package me.kright.prostor.voices

import me.kright.prostor.sound.*

import scala.collection.immutable.ArraySeq

/** An engine by its firings. What is heard of a flow of gas is how fast it changes; the pipe and the box of the air filter ring at tones of their own, which stay as the revolutions go up, and that makes an engine of a buzz.
 *
 * @param gains  by output
 * @param shares of the firings, if somebody knows them */
private[voices] final class EngineMachine(sound: EngineSound, seed: Long, gains: ArraySeq[Double], shares: PulseShares | Null) extends VoiceMachine[EngineMachine] {
  private val count = sound.firings.size
  private val hasIntake = sound.intake.levelDb > Double.NegativeInfinity
  private val hasExhaust = sound.exhaust.levelDb > Double.NegativeInfinity
  private val hasBlock = sound.block.levelDb > Double.NegativeInfinity
  private val hasBody = sound.body.levelDb > Double.NegativeInfinity
  private val hasHum = hasExhaust && sound.hum > 0
  private val hasValves = hasBlock && sound.block.valves > 0
  private val hasKnock = hasBlock && sound.block.knock > 0
  private val (ofIntake, ofExhaust, ofBlock, ofBody) = (gains(EngineVoice.intake), gains(EngineVoice.exhaust), gains(EngineVoice.block), gains(EngineVoice.body))

  private val out = new PulseTrain(sound.firings, strengths(sound.exhaust.strengths), seed + 1)
  private val in = new PulseTrain(sound.firings, strengths(sound.intake.strengths), seed + 2)
  /** A piston pushes out what is left, a whole stroke long and whatever the load: a low tone without overtones. By half of the way between two firings after the blow of its valve the two add up. */
  private val strokes = new PulseTrain(sound.firings.map(firing => (firing + EngineMachine.strokeAfter / count) % 1), ArraySeq.fill(count)(1.0), seed + 8)
  private val valves = PulseTrain.even(ArraySeq.tabulate(2 * count)(i => EngineMachine.valves(i % EngineMachine.valves.size)), seed + 3)
  private val knocks = new PulseTrain(sound.firings, ArraySeq.fill(count)(1.0), seed + 9)
  private val shakes = new PulseTrain(sound.firings, strengths(sound.body.strengths), seed + 10)
  private val pipe = new Rings(sound.exhaust.rings)
  private val box = new Rings(sound.intake.rings)
  private val walls = new Rings(sound.block.rings)
  private val floor = new Rings(sound.body.rings)
  private val breath = new NoiseBand(sound.exhaust.noiseHertz, sound.exhaust.noiseOctaves, seed + 4)
  private val hiss = new NoiseBand(sound.intake.noiseHertz, sound.intake.noiseOctaves, seed + 5)
  private val clatter = new NoiseBand(sound.block.valvesHertz, sound.block.valvesOctaves, seed + 6)
  /** without them the noise of the gas hisses at any load */
  private val wool = new Silencer(sound.exhaust.silencer)
  private val paper = new Silencer(sound.intake.silencer)
  private val lid = new Silencer(sound.block.silencer)
  private val seat = new Silencer(sound.body.silencer)
  /** no engine turns quite evenly, least of all one that idles */
  private val slowly = new NoiseBand(hertz = 2.5, octaves = 2, seed + 7)
  private var outBefore, inBefore, strokeBefore, knockBefore, shakeBefore = 0.0
  /** what the silencer has let out of the strokes */
  private var smoothed = 0.0
  private val lift = sound.idleLiftDb / (20 * Math.log10(sound.cruiseRpm / sound.idleRpm))
  private val (liftedFrom, liftedTo) = (0.7 * sound.idleRpm / 60, sound.cruiseRpm / 60)
  /** seconds that each cylinder is heard later than the one with the shortest pipe */
  private val outLater = later(sound.exhaust, EngineMachine.hot)
  private val inLater = later(sound.intake, EngineMachine.cold)
  out.shares = shares
  knocks.shares = shares
  shakes.shares = shares
  strokes.width = Math.min(0.25, 1.0 / count)
  strokes.rise = 0.5
  strokes.unevenness = sound.unevenness
  shakes.width = Math.min(0.25, 1.0 / count)
  shakes.rise = 0.4
  in.width = 0.30
  in.rise = 0.35
  valves.width = 0.2 / count
  valves.rise = 0.15
  valves.unevenness = 0.12
  knocks.rise = 0.2
  knocks.unevenness = 0.15

  def goOnFrom(before: EngineMachine): Unit = {
    out.goOnFrom(before.out)
    in.goOnFrom(before.in)
    strokes.goOnFrom(before.strokes)
    valves.goOnFrom(before.valves)
    knocks.goOnFrom(before.knocks)
    shakes.goOnFrom(before.shakes)
  }

  def render(from: Array[Double], to: Array[Double], pascals: Array[Array[Float]]): Unit = {
    // it stands
    if (from(0) < 0.5 && to(0) < 0.5) return

    val pull = to(1)
    val slowness = 1 - Math.min(1, to(0) * 60 / sound.limitRpm)
    // of a round, two turns. A valve that opens lets the gas out within some milliseconds at any speed, the sooner the higher its pressure
    val rounds = to(0) / 2
    out.width = Math.min(0.25, 0.06 + 0.012 * rounds)
    out.rise = Math.min(0.45, (0.012 + (sound.attack + 0.0011 * (1 - pull)) * rounds) / out.width)
    // one that idles stumbles
    out.unevenness = sound.unevenness + sound.stumble * (1 - pull) * slowness
    in.unevenness = 2 * sound.unevenness + 1.6 * sound.stumble * slowness
    shakes.unevenness = out.unevenness
    knocks.width = Math.min(0.25, 0.01 + 0.002 * rounds)
    val wanders = sound.wander * (1 + 1.25 * (1 - pull) * slowness)
    var i = 0
    while (i < count) {
      out.later(i) = outLater(i) * rounds
      strokes.later(i) = out.later(i)
      in.later(i) = inLater(i) * rounds
      i += 1
    }
    i = 0
    while (i < SoundBlock.frames) {
      val share = i.toDouble / SoundBlock.frames
      val hertz = (from(0) + (to(0) - from(0)) * share) * (1 + wanders * slowly.next())
      val load = from(1) + (to(1) - from(1)) * share
      val throttle = from(2) + (to(2) - from(2)) * share
      val round = hertz / 2 / SoundBlock.rate
      val strength = Math.pow(liftedTo / Math.clamp(hertz, liftedFrom, liftedTo), lift)

      if (hasExhaust) {
        val open = sound.exhaust.closed + (1 - sound.exhaust.closed) * load
        val now = out.next(round)
        val push = (now - outBefore) * SoundBlock.rate * open
        outBefore = now
        val blown = wool.next(pipe.next(push) + sound.exhaust.noise * now * hertz * breath.next() * open)
        val low = if (hasHum) sound.hum * EngineMachine.ofStrokes * Math.sqrt(strength) * pushedOut(round) else 0
        pascals(EngineVoice.exhaust)(i) = (ofExhaust * (strength * blown + low)).toFloat
      }
      if (hasIntake) {
        val open = sound.intake.closed + (1 - sound.intake.closed) * throttle
        val now = in.next(round)
        val pulled = (now - inBefore) * SoundBlock.rate * open
        inBefore = now
        pascals(EngineVoice.intake)(i) = (ofIntake * strength * paper.next(box.next(pulled) + sound.intake.noise * now * hertz * hiss.next() * open)).toFloat
      }
      if (hasBlock) {
        val clatters = clatter.next() * hertz
        val ofValves = if (hasValves) sound.block.valves * valves.next(round) * clatters * (0.3 + 0.7 * load) else 0
        val ofKnocks = if (hasKnock) sound.block.knock * knocked(round, clatters) * (0.6 + 0.4 * load) else 0
        pascals(EngineVoice.block)(i) = (ofBlock * strength * lid.next(ofValves + ofKnocks)).toFloat
      }
      if (hasBody) {
        val open = sound.body.closed + (1 - sound.body.closed) * load
        val now = shakes.next(round)
        // the other way round it would take from the low tone of the exhaust
        pascals(EngineVoice.body)(i) = (-ofBody * strength * seat.next(floor.next((now - shakeBefore) * SoundBlock.rate * open))).toFloat
        shakeBefore = now
      }
      i += 1
    }
  }

  private def pushedOut(round: Double): Double = {
    val now = strokes.next(round)
    smoothed += EngineMachine.follows * ((now - strokeBefore) * SoundBlock.rate - smoothed)
    strokeBefore = now
    smoothed
  }

  private def knocked(round: Double, clatters: Double): Double = {
    val now = knocks.next(round)
    val rings = walls.next((now - knockBefore) * SoundBlock.rate)
    knockBefore = now
    0.2 * rings + now * clatters
  }

  private def later(duct: DuctSound, speed: Double): Array[Double] = Array.tabulate(count)(i => (duct.pipes(i % duct.pipes.size) - duct.pipes.min) / speed)

  private def strengths(told: ArraySeq[Double]): ArraySeq[Double] = ArraySeq.tabulate(count)(i => told(i % told.size))
}


private object EngineMachine {
  /** of the way between two firings */
  private inline val strokeAfter = 0.52
  private inline val ofStrokes = 3.5
  /** m/s, of sound in a gas of 500 °C, and in air */
  private inline val hot = 560.0
  private inline val cold = 340.0
  /** The silencer evens the strokes out above 25 Hz, by as much as they grow with the revolutions: their tone is as loud at any. */
  private val follows = 1 - Math.exp(-2 * Math.PI * 25 / SoundBlock.rate)
  private val valves = ArraySeq(1.0, 0.7, 0.9, 0.8, 1.1, 0.6, 0.95, 0.85)
}

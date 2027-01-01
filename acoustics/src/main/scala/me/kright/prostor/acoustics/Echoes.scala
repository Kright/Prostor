package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dVector}
import me.kright.prostor.sound.mixing.Samples
import me.kright.prostor.sound.{SoundBlock, SoundSource, SpaceBlock, SpaceListener}

/** The mixer's side of all echoes: which sound goes to which place, and what comes back from four directions of the world. */
private[acoustics] final class Echoes(context: PhononContext, simulator: PhononSimulator, quality: AcousticQuality) extends AutoCloseable {
  val places: Array[EchoPlace] = Array.fill(quality.places)(new EchoPlace)
  /** what is heard from each direction, for the head */
  val answers: Array[SpaceBlock] = Array.tabulate(PhononEcho.directions) { i =>
    val block = new SpaceBlock
    block.way = SpaceBlock.ways + i
    block.metres = Echoes.far
    block
  }

  private val folds = simulator.params.map(new PhononEcho(context, _, simulator.samples))
  /** by the rays: how the place around the listener rings on, and at which tones */
  val enclosure: Enclosure = new Enclosure(simulator, quality.places)
  private val tail = new EchoTail(places, simulator.samples)
  private val hum = new Hum(places)
  private val toldTail = new Array[Double](Enclosure.tailNumbers(quality.places))
  private val toldRoom = new Array[Double](Hum.numbers)
  /** blocks until the last sound has rung out in a response */
  private val responseBlocks = simulator.samples / SoundBlock.frames + 2
  /** of the ways: their place or -1, what they were multiplied with, and the block, the place and the power they were heard with */
  private val placeOf = Array.fill(SpaceBlock.ways)(-1)
  private val sent, powers, xs, ys, zs, metres = new Array[Double](SpaceBlock.ways)
  private val heardIn = new Array[Long](SpaceBlock.ways)
  private val isLeaving = new Array[Boolean](SpaceBlock.ways)
  private val question = new Array[Double](4)
  private var ringing = 0

  /** before its shadow: a wall that hides a car throws back no less of it, and by what goes to all sides */
  def send(heard: SpaceBlock, block: Long): Unit = {
    val way = heard.way
    xs(way) = heard.x
    ys(way) = heard.y
    zs(way) = heard.z
    metres(way) = heard.metres
    heardIn(way) = block
    val peak = Samples.peak(heard.around) * heard.busGain * heard.echoGain
    powers(way) = if (heard.isFirst) peak * peak else Math.max(powers(way) * Echoes.kept, peak * peak)
    if (heard.isFirst || (placeOf(way) >= 0 && !places(placeOf(way)).isUsed)) placeOf(way) = -1
    val isNew = placeOf(way) < 0
    if (isNew) {
      placeOf(way) = placeFor(way)
      isLeaving(way) = false
    }
    val place = places(placeOf(way))
    if (place.leader == way || place.ledIn < block - 1) lead(place, way, block)

    val from = if (heard.isFirst) loudness(heard, place) else if (isNew) 0.0 else sent(way)
    sent(way) = if (isLeaving(way)) 0 else loudness(heard, place)
    Samples.addTo(place.input, heard.around, from, sent(way))
    place.quiet = 0
    if (isLeaving(way)) placeOf(way) = -1
  }

  /** a metre away, and less for what is farther than the place it shares */
  private def loudness(heard: SpaceBlock, place: EchoPlace): Double = {
    val listener = heard.listener
    val share = if (square(place, heard.way) < Echoes.near * Echoes.near) 1.0 else {
      val x = place.x - listener.x
      val y = place.y - listener.y
      val z = place.z - listener.z
      Math.min(1.0, Math.sqrt(x * x + y * y + z * z) / Math.max(heard.metres, heard.radius))
    }
    Math.max(heard.metres, heard.radius) * heard.busGain * heard.echoGain * share
  }

  private def lead(place: EchoPlace, way: Int, block: Long): Unit = {
    place.leader = way
    place.ledIn = block
    place.power = powers(way)
    place.x = xs(way)
    place.y = ys(way)
    place.z = zs(way)
    place.metres = metres(way)
  }

  private def square(place: EchoPlace, way: Int): Double = {
    val x = place.x - xs(way)
    val y = place.y - ys(way)
    val z = place.z - zs(way)
    x * x + y * y + z * z
  }

  /** the nearest if it is near, else a new one, else the nearest */
  private def placeFor(way: Int): Int = {
    var nearest, free = -1
    var i = 0
    while (i < places.length) {
      if (!places(i).isUsed) free = i
      else if (nearest < 0 || square(places(i), way) < square(places(nearest), way)) nearest = i
      i += 1
    }
    if (free < 0 || (nearest >= 0 && square(places(nearest), way) < Echoes.near * Echoes.near)) return nearest
    begin(free)
    free
  }

  /** now and then: the loudest sound that is far from its place gets one of its own, if there is one or a much quieter one has it */
  private def rearrange(block: Long): Unit = {
    var loudest = -1
    var way = 0
    while (way < placeOf.length) {
      if (placeOf(way) >= 0 && heardIn(way) == block && square(places(placeOf(way)), way) > Echoes.near * Echoes.near && (loudest < 0 || powers(way) > powers(loudest))) loudest = way
      way += 1
    }
    if (loudest < 0) return
    var quietest = 0
    var i = 0
    while (i < places.length) {
      if (!places(i).isUsed) {
        isLeaving(loudest) = true
        return
      }
      if (places(i).power < places(quietest).power) quietest = i
      i += 1
    }
    val place = places(quietest)
    if (powers(loudest) > Echoes.louder * place.power) {
      lead(place, loudest, block)
      place.wanted += 1
      if (placeOf(loudest) != quietest) isLeaving(loudest) = true
    }
  }

  /** what the rays are asked in this block */
  def ask(listener: SpaceListener, block: Long): Unit = {
    if (block % Echoes.apart == 0) rearrange(block)
    var i = 0
    while (i < places.length) {
      val place = places(i)
      if (place.isUsed && listener.isCut) place.isCut = true
      question(0) = if (place.isUsed) place.wanted.toDouble else 0.0
      question(1) = place.x
      question(2) = place.y
      question(3) = place.z
      place.asked.write(question)
      i += 1
    }
  }

  private def begin(place: Int): Unit = {
    places(place).begin()
    folds(place).reset()
    tail.begin(place)
  }

  /** makes [[answers]], and hums into the ears of the listener
   *
   * @param isOver there are no walls any more
   * @return whether there is anything in them */
  def answer(listener: SpaceListener, isOver: Boolean): Boolean = {
    clear()
    val isKnown = !isOver && isAnyKnown
    if (isKnown && enclosure.tail.read(toldTail)) tail.follow(toldTail)
    if (isKnown && enclosure.room.read(toldRoom)) hum.follow(toldRoom)
    var isHeard = tail.addTo(answers, isKnown)
    val isHumming = hum.addTo(listener, isKnown)
    var i = 0
    while (i < places.length) {
      if (places(i).isUsed) {
        isHeard = true
        fold(i, isOver)
      }
      i += 1
    }
    if (isHeard) ringing = SpaceBlock.ringBlocks
    else if (ringing > 0) {
      ringing -= 1
    } else {
      isSilent = true
      return isHumming
    }
    turn(listener)
    true
  }

  /** what the rays have told is of where the listener is; if nothing sounds it stays */
  private def isAnyKnown: Boolean = {
    var isAnyUsed = false
    var i = 0
    while (i < places.length) {
      val place = places(i)
      if (place.isUsed) {
        isAnyUsed = true
        if (place.traced >= place.needed && !place.isCut) return true
      }
      i += 1
    }
    !isAnyUsed
  }

  private var isSilent = true

  private def clear(): Unit = {
    var i = 0
    while (i < answers.length) {
      java.util.Arrays.fill(answers(i).samples, 0f)
      i += 1
    }
  }

  private def fold(index: Int, isOver: Boolean): Unit = {
    val (place, echo) = (places(index), folds(index))
    val from = place.gate
    val isKnown = place.traced >= place.needed && !place.isCut && !isOver
    place.gate = if (isKnown) Math.min(1.0, from + Echoes.fadeStep) else Math.max(0.0, from - Echoes.fadeStep)
    echo.fold(place.input)
    java.util.Arrays.fill(place.input, 0f)
    if (from > 0 || place.gate > 0) {
      var i = 0
      while (i < answers.length) {
        Samples.addTo(answers(i).samples, echo.channels(i), from, place.gate)
        i += 1
      }
    }
    place.quiet += 1
    if (place.quiet > responseBlocks || (isOver && place.gate == 0 && !place.isMirrored)) place.isUsed = false
    else if (place.isCut && place.gate == 0 && !place.isMirrored) {
      begin(index)
      // what goes on comes in within a block: a wave cut in the middle is a step, and all walls would hiss with it
      var way = 0
      while (way < sent.length) {
        if (placeOf(way) == index) sent(way) = 0
        way += 1
      }
    }
  }

  private def turn(listener: SpaceListener): Unit = {
    val turn = Pga3dRotor(s = listener.s, xy = listener.xy, xz = listener.xz, yz = listener.yz)
    val one = 1 / turn.normSquare
    var i = 0
    while (i < answers.length) {
      val answer = answers(i)
      val from = turn.reverseSandwich(Pga3dVector(PhononEcho.xs(i) * one, PhononEcho.ys(i) * one, PhononEcho.zs(i) * one))
      answer.isFirst = isSilent
      answer.fromX = if (isSilent) from.x else answer.toX
      answer.fromY = if (isSilent) from.y else answer.toY
      answer.fromZ = if (isSilent) from.z else answer.toZ
      answer.toX = from.x
      answer.toY = from.y
      answer.toZ = from.z
      if (listener.from != 1 || listener.to != 1) Samples.multiply(answer.samples, listener.from, listener.to)
      answer.left = listener.left
      answer.right = listener.right
      i += 1
    }
    isSilent = false
  }

  def close(): Unit = for (fold <- folds) fold.close()
}


private[acoustics] object Echoes {
  /** metres: sounds that are nearer to each other share a place */
  private inline val near = 5.0
  /** blocks between two runs of the rays, 150 ms */
  inline val apart = 28
  /** 6 dB, or two sounds would take a place from each other in turn */
  private inline val louder = 4.0
  /** of its power a block, for what beats */
  private inline val kept = 0.97
  /** of what is heard, a block */
  inline val fadeStep = 0.25
  /** metres: no echo is in the middle of the head */
  private inline val far = 100.0
}

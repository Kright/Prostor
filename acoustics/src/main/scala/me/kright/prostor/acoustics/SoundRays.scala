package me.kright.prostor.acoustics

import me.kright.prostor.sound.SpaceBlock

/** What the thread of the rays does again and again: changes the walls, looks who is behind them, and finds the echoes. One thread at a time. */
private[acoustics] final class SoundRays(context: PhononContext, walls: Walls, shadows: Shadows, echoes: Echoes, mirrors: MirrorImages, simulator: PhononSimulator) {
  /** by the mixer: the block, x, y, z of the listener */
  val listener: SharedNumbers = new SharedNumbers(4)

  @volatile var areMirrored = true

  private val tracer = new ShadowTracer(context, walls)
  private val finder = new MirrorFinder(walls, tracer)
  private val here, place, told = new Array[Double](4)
  private val question = new Array[Double](6)
  private val wanted = new Array[Long](echoes.places.length)
  private val answered = new Array[Long](echoes.places.length)
  private val isUsed, isNew = new Array[Boolean](echoes.places.length)
  private var shadowsAt, echoesAt = 0L

  /** @param apart blocks from one look at the shadows to the next */
  def step(apart: Int): Unit = {
    walls.applyChanges()
    if (!listener.read(here)) return
    val block = here(0).toLong
    if (block == 0) return
    if (block - shadowsAt >= apart && !walls.areNone) {
      shadowsAt = block
      findShadows(block)
      if (areMirrored) findMirrors()
    }
    if (walls.standing.length > 0) findEchoes(block)
  }

  private def findShadows(block: Long): Unit = {
    var way = 0
    while (way < SpaceBlock.ways) {
      // one that was heard a little before the listener was told is heard still
      if (shadows.asked(way).read(question) && question(0) > 0 && question(1) >= block - 3) {
        tracer.trace(here(1), here(2), here(3), question(2), question(3), question(4), question(5))
        shadows.behind.set(way, tracer.behind)
        told(0) = question(0)
        told(1) = tracer.low
        told(2) = tracer.middle
        told(3) = tracer.high
        shadows.told(way).write(told)
      }
      way += 1
    }
  }

  private def findMirrors(): Unit = {
    var i = 0
    while (i < wanted.length) {
      if (echoes.places(i).asked.read(place) && place(0) > 0) finder.find(here(1), here(2), here(3), place(1), place(2), place(3), mirrors.told(i))
      i += 1
    }
  }

  private def findEchoes(block: Long): Unit = {
    var isAsked, isHurried = false
    var listenerY = here(2)
    var i = 0
    while (i < wanted.length) {
      // what is written just now is as it was
      if (echoes.places(i).asked.read(place)) {
        wanted(i) = place(0).toLong
        isUsed(i) = wanted(i) > 0
        if (isUsed(i)) {
          tracer.trace(here(1), here(2), here(3), place(1), place(2), place(3), radius = 0)
          listenerY = tracer.listenerY
          isAsked = true
          if (echoes.places(i).traced < wanted(i)) isHurried = true
        }
        simulator.place(i, isUsed(i), place(1), if (isUsed(i)) tracer.sourceY else 0, place(3))
      }
      i += 1
    }
    if (!isAsked || (!isHurried && block - echoesAt < Echoes.apart)) return

    echoesAt = block
    simulator.run(here(1), listenerY, here(3), areMirrored)
    // a cut gives all places away, and only then no sound is where it was
    var isElsewhere = true
    i = 0
    while (i < wanted.length) {
      isNew(i) = wanted(i) != answered(i)
      if (isUsed(i)) {
        if (!isNew(i)) isElsewhere = false
        answered(i) = wanted(i)
      }
      i += 1
    }
    echoes.enclosure.look(here(1), listenerY, here(3), isElsewhere, isUsed, isNew)
    i = 0
    while (i < wanted.length) {
      if (wanted(i) > 0) echoes.places(i).traced = wanted(i)
      i += 1
    }
  }
}

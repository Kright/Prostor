package me.kright.prostor.acoustics

import me.kright.prostor.sound.SpaceBlock

import java.util.concurrent.atomic.AtomicReferenceArray

/** The mixer's side of all shadows: asks the thread of the rays about each way and filters it by what is known. */
private[acoustics] final class Shadows(context: PhononContext, walls: Walls) {
  /** for each way: its run, the block, x, y, z, radius */
  val asked: Array[SharedNumbers] = Array.fill(SpaceBlock.ways)(new SharedNumbers(6))
  /** and back: the run, low, middle, high */
  val told: Array[SharedNumbers] = Array.fill(SpaceBlock.ways)(new SharedNumbers(4))
  val behind: AtomicReferenceArray[String | Null] = new AtomicReferenceArray(SpaceBlock.ways)

  private val filters = Array.fill(SpaceBlock.ways)(new ShadowFilter)
  /** one more for each sound that begins: an answer to another is none */
  private val runs = new Array[Int](SpaceBlock.ways)
  private val tracer = new ShadowTracer(context, walls)
  private val question = new Array[Double](6)
  private val answer = new Array[Double](4)

  /** @param isBlind nobody may be asked any more: shadows go */
  def cast(heard: SpaceBlock, block: Long, isBlind: Boolean): Unit = {
    val way = heard.way
    val filter = filters(way)
    if (heard.isFirst) {
      runs(way) += 1
      filter.aim(1, 1, 1)
      filter.arrive()
    }
    if (isBlind || heard.isCarried || walls.areNone) {
      if (filter.isOpen) return
      filter.aim(1, 1, 1)
      behind.setPlain(way, null)
    } else {
      ask(heard, block)
      if (heard.isFirst) {
        look(heard, filter)
        filter.arrive()
      } else if (told(way).read(answer) && answer(0) == runs(way)) filter.aim(answer(1), answer(2), answer(3))
    }
    filter.process(heard.samples)
    tell(heard, filter)
  }

  private def ask(heard: SpaceBlock, block: Long): Unit = {
    question(0) = runs(heard.way)
    question(1) = block.toDouble
    question(2) = heard.x
    question(3) = heard.y
    question(4) = heard.z
    question(5) = heard.radius
    asked(heard.way).write(question)
  }

  /** A sound that begins does not wait for the other thread: its first blow would come through the wall. */
  private def look(heard: SpaceBlock, filter: ShadowFilter): Unit = {
    if (!walls.enter()) {
      // so rare that nobody will notice
      filter.aim(ShadowTracer.least.low, ShadowTracer.least.middle, ShadowTracer.least.high)
      return
    }
    try {
      val listener = heard.listener
      tracer.trace(listener.x, listener.y, listener.z, heard.x, heard.y, heard.z, heard.radius)
    } finally walls.leave()
    filter.aim(tracer.low, tracer.middle, tracer.high)
    behind.setPlain(heard.way, tracer.behind)
  }

  private def tell(heard: SpaceBlock, filter: ShadowFilter): Unit = {
    val source = heard.source
    if (source == null) return
    val passing = filter.middle * filter.middle
    if (Math.abs(source.passing - passing) > 1e-3 || (passing == 1 && source.passing != 1)) source.passing = passing
    val by = if (passing == 1) null else behind.get(heard.way)
    if (source.behind ne by) source.behind = by
  }
}

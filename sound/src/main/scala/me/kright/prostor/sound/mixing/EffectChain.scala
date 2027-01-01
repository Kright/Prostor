package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.{SoundBlock, SoundBus, SoundEffect}

import scala.collection.immutable.ArraySeq

/** The effects of a bus one after another. An instance that is told again goes on as it was, and between two of those one that comes rises beside what it gets, one that goes falls,
 * and where some go and others come both rows get the same and their outputs are crossfaded. */
private[mixing] final class EffectChain {
  /** what the links are, or will be once their fades are over */
  private var told = ArraySeq.empty[SoundEffect]
  private var links = Array.fill(EffectChain.most)(new EffectLink)
  private var spare = Array.fill(EffectChain.most)(new EffectLink)
  private var count = 0
  /** of `spare` */
  private var size = 0
  /** of all that come in place of others, 0 to 1; below 1 another list waits */
  private var replaced = 1.0
  private val dryLeft, dryRight, comingLeft, comingRight = new Array[Float](SoundBlock.frames)
  /** what one of them has thrown last */
  @volatile var fault: String | Null = null

  def isEmpty: Boolean = count == 0

  /** once a block */
  def follow(all: ArraySeq[SoundEffect]): Unit = if ((all ne told) && replaced == 1) {
    size = 0
    var isMoved = false
    var link, first, i = 0
    while (i <= all.size) {
      val at = if (i < all.size) find(all(i)) else count
      if (at >= link) {
        change(link, at, all, first, i)
        if (at < count) put(all(i), EffectSide.Alone, links(at).share, isRising = true, links(at).silentUntil)
        link = at + 1
        first = i + 1
      } else if (at >= 0) isMoved = true
      i += 1
    }
    // one that stands farther back now has fallen where it was, and comes when it is gone from there
    if (!isMoved) told = all
    exchange()
  }

  /** @param number of the block */
  def process(left: Array[Float], right: Array[Float], number: Long): Unit = {
    val from = replaced
    replaced = Math.min(1.0, from + 1.0 / SoundPath.fadeBlocks)
    var isOver = from < 1 && replaced == 1
    var i = 0
    while (i < count) {
      val link = links(i)
      if (link.side == EffectSide.Alone) {
        val before = link.share
        link.share = if (link.isRising) Math.min(1.0, before + 1.0 / SoundPath.fadeBlocks) else Math.max(0.0, before - 1.0 / SoundPath.fadeBlocks)
        run(link, left, right, before, number)
        if (link.share == 0) isOver = true
        i += 1
      } else i = replace(i, left, right, from, number)
    }
    if (isOver) dropGone()
  }

  /** while nothing sounds: nobody hears what is replaced */
  def settle(): Unit = if (replaced < 1) {
    replaced = 1
    dropGone()
  }

  def clear(): Unit = {
    told = ArraySeq.empty
    replaced = 1
    size = 0
    exchange()
  }

  /** @param first of those that leave; after them stand those that come
   * @return the link after both */
  private def replace(first: Int, left: Array[Float], right: Array[Float], from: Double, number: Long): Int = {
    System.arraycopy(left, 0, comingLeft, 0, left.length)
    System.arraycopy(right, 0, comingRight, 0, right.length)
    var i = first
    while (i < count && links(i).side != EffectSide.Alone) {
      val link = links(i)
      if (link.side == EffectSide.Leaving) run(link, left, right, link.share, number) else run(link, comingLeft, comingRight, link.share, number)
      i += 1
    }
    blend(comingLeft, left, 1 - from, 1 - replaced)
    blend(comingRight, right, 1 - from, 1 - replaced)
    i
  }

  /** @param from its share as the last block ended */
  private def run(link: EffectLink, left: Array[Float], right: Array[Float], from: Double, number: Long): Unit = if (number >= link.silentUntil) {
    val isWhole = from == 1 && link.share == 1
    if (!isWhole) {
      System.arraycopy(left, 0, dryLeft, 0, left.length)
      System.arraycopy(right, 0, dryRight, 0, right.length)
    }
    try {
      link.effect.nn.process(left, right)
      if (!Samples.areFinite(left) || !Samples.areFinite(right)) throw new ArithmeticException("it has made what is no number")
    } catch { case e: Throwable =>
      fail(link.effect.nn, e)
      link.silentUntil = number + SoundMixer.retryBlocks
      java.util.Arrays.fill(left, 0f)
      java.util.Arrays.fill(right, 0f)
    }
    if (!isWhole) {
      blend(dryLeft, left, from, link.share)
      blend(dryRight, right, from, link.share)
    }
  }

  private def fail(effect: SoundEffect, e: Throwable): Unit = fault = s"${effect.getClass.getSimpleName}: $e"

  private def blend(dry: Array[Float], wet: Array[Float], from: Double, to: Double): Unit = {
    val step = ((to - from) / wet.length).toFloat
    val first = from.toFloat + step
    var i = 0
    while (i < wet.length) {
      wet(i) = dry(i) + (wet(i) - dry(i)) * (first + step * i)
      i += 1
    }
  }

  private def find(effect: SoundEffect): Int = {
    var i = count - 1
    while (i >= 0 && (links(i).effect.asInstanceOf[AnyRef] ne effect)) i -= 1
    i
  }

  /** the links from `from` until `end` go, and of `all` those from `first` until `last` come that are nowhere yet */
  private def change(from: Int, end: Int, all: ArraySeq[SoundEffect], first: Int, last: Int): Unit = {
    var coming = 0
    var i = first
    while (i < last) {
      if (find(all(i)) < 0) coming += 1
      i += 1
    }
    val isReplaced = from < end && coming > 0
    i = from
    while (i < end) {
      val link = links(i)
      put(link.effect.nn, if (isReplaced) EffectSide.Leaving else EffectSide.Alone, link.share, isRising = false, link.silentUntil)
      i += 1
    }
    i = first
    while (i < last) {
      if (find(all(i)) < 0) {
        if (isReplaced) takeOver(all, first, i, from, end)
        put(all(i), if (isReplaced) EffectSide.Coming else EffectSide.Alone, share = if (isReplaced) 1 else 0, isRising = true, silentUntil = 0)
      }
      i += 1
    }
    if (isReplaced) replaced = 0
  }

  /** the second compressor that comes goes on from the second that leaves */
  private def takeOver(all: ArraySeq[SoundEffect], first: Int, i: Int, from: Int, end: Int): Unit = {
    val kind = all(i).getClass
    var before = 0
    var k = first
    while (k < i) {
      if ((all(k).getClass eq kind) && find(all(k)) < 0) before += 1
      k += 1
    }
    k = from
    while (k < end) {
      val leaving = links(k).effect.nn
      if (leaving.getClass eq kind) {
        if (before == 0) try all(i).takeOver(leaving) catch { case e: Throwable => fail(all(i), e) }
        before -= 1
      }
      k += 1
    }
  }

  private def put(effect: SoundEffect, side: EffectSide, share: Double, isRising: Boolean, silentUntil: Long): Unit = if (size < EffectChain.most) {
    spare(size).set(effect, side, share, isRising, silentUntil)
    size += 1
  }

  private def dropGone(): Unit = {
    size = 0
    var i = 0
    while (i < count) {
      val link = links(i)
      val isGone = if (link.side == EffectSide.Leaving) replaced == 1 else link.share == 0 && !link.isRising
      if (!isGone) put(link.effect.nn, if (replaced == 1) EffectSide.Alone else link.side, link.share, link.isRising, link.silentUntil)
      i += 1
    }
    exchange()
  }

  private def exchange(): Unit = {
    val old = links
    links = spare
    spare = old
    count = size
    var i = 0
    while (i < spare.length) {
      spare(i).effect = null
      i += 1
    }
  }
}


private[mixing] object EffectChain {
  /** those that are told, and twice as many that fall */
  private val most = 3 * SoundBus.mostEffects
}

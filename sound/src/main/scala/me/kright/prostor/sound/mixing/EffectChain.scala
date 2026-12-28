package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.{SoundBlock, SoundBus, SoundEffect}

import scala.collection.immutable.ArraySeq

/** The effects of a bus one after another. One that has come rises beside what it gets, one that has gone falls, and an old one goes on as it was. */
private[mixing] final class EffectChain {
  private var told = ArraySeq.empty[SoundEffect]
  private var effects = new Array[SoundEffect | Null](EffectChain.most)
  private var shares = new Array[Double](EffectChain.most)
  private var isRising = new Array[Boolean](EffectChain.most)
  private var silentUntil = new Array[Long](EffectChain.most)
  private var count = 0
  private var spareEffects = new Array[SoundEffect | Null](EffectChain.most)
  private var spareShares = new Array[Double](EffectChain.most)
  private var spareRising = new Array[Boolean](EffectChain.most)
  private var spareUntil = new Array[Long](EffectChain.most)
  private var size = 0
  private val dryLeft = new Array[Float](SoundBlock.frames)
  private val dryRight = new Array[Float](SoundBlock.frames)
  /** what one of them has thrown last */
  @volatile var fault: String | Null = null

  def isEmpty: Boolean = count == 0

  def follow(all: ArraySeq[SoundEffect]): Unit = if (all ne told) {
    told = all
    size = 0
    var old = 0
    var i = 0
    while (i < all.size) {
      val at = find(all(i))
      while (old < at) {
        fall(old)
        old += 1
      }
      if (at >= 0) put(all(i), shares(at), rises = true, silentUntil(at)) else put(all(i), 0, rises = true, until = 0)
      old = Math.max(old, at + 1)
      i += 1
    }
    while (old < count) {
      fall(old)
      old += 1
    }
    exchange()
  }

  /** @param number of the block */
  def process(left: Array[Float], right: Array[Float], number: Long): Unit = {
    var hasGone = false
    var i = 0
    while (i < count) {
      val from = shares(i)
      val to = if (isRising(i)) Math.min(1.0, from + 1.0 / SoundPath.fadeBlocks) else Math.max(0.0, from - 1.0 / SoundPath.fadeBlocks)
      shares(i) = to
      if (number >= silentUntil(i)) {
        if (from < 1 || to < 1) {
          System.arraycopy(left, 0, dryLeft, 0, left.length)
          System.arraycopy(right, 0, dryRight, 0, right.length)
          run(i, left, right, number)
          blend(dryLeft, left, from, to)
          blend(dryRight, right, from, to)
        } else run(i, left, right, number)
      }
      if (to == 0) hasGone = true
      i += 1
    }
    if (hasGone) dropSilent()
  }

  private def run(i: Int, left: Array[Float], right: Array[Float], number: Long): Unit = {
    try {
      effects(i).nn.process(left, right)
      if (!Samples.areFinite(left) || !Samples.areFinite(right)) throw new ArithmeticException("it has made what is no number")
    } catch { case e: Throwable =>
      fault = s"${effects(i).getClass.getSimpleName}: $e"
      silentUntil(i) = number + SoundMixer.retryBlocks
      java.util.Arrays.fill(left, 0f)
      java.util.Arrays.fill(right, 0f)
    }
  }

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
    while (i >= 0 && (effects(i).asInstanceOf[AnyRef] ne effect)) i -= 1
    i
  }

  /** an old one, if it is not among the new ones at another place */
  private def fall(i: Int): Unit = {
    var isKept = false
    var k = 0
    while (k < told.size) {
      if (told(k) eq effects(i).asInstanceOf[AnyRef]) isKept = true
      k += 1
    }
    if (!isKept) put(effects(i).nn, shares(i), rises = false, silentUntil(i))
  }

  private def put(effect: SoundEffect, share: Double, rises: Boolean, until: Long): Unit = if (size < EffectChain.most) {
    spareEffects(size) = effect
    spareShares(size) = share
    spareRising(size) = rises
    spareUntil(size) = until
    size += 1
  }

  private def dropSilent(): Unit = {
    size = 0
    var i = 0
    while (i < count) {
      if (shares(i) > 0) put(effects(i).nn, shares(i), isRising(i), silentUntil(i))
      i += 1
    }
    exchange()
  }

  private def exchange(): Unit = {
    val (oldEffects, oldShares, oldRising, oldUntil) = (effects, shares, isRising, silentUntil)
    effects = spareEffects
    shares = spareShares
    isRising = spareRising
    silentUntil = spareUntil
    spareEffects = oldEffects
    spareShares = oldShares
    spareRising = oldRising
    spareUntil = oldUntil
    count = size
    java.util.Arrays.fill(spareEffects.asInstanceOf[Array[AnyRef | Null]], null)
  }
}


private[mixing] object EffectChain {
  /** those that are told, and twice as many that fall */
  private val most = 3 * SoundBus.mostEffects
}

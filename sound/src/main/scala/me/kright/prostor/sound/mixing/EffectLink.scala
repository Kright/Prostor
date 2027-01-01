package me.kright.prostor.sound.mixing

import me.kright.prostor.sound.SoundEffect

/** An effect in an [[EffectChain]]. */
private[mixing] final class EffectLink {
  var effect: SoundEffect | Null = null
  var side: EffectSide = EffectSide.Alone
  /** 0 to 1: the rest is what it gets */
  var share = 0.0
  var isRising = false
  /** the block until which it is left out, for it has failed */
  var silentUntil = 0L

  def set(effect: SoundEffect, side: EffectSide, share: Double, isRising: Boolean, silentUntil: Long): Unit = {
    this.effect = effect
    this.side = side
    this.share = share
    this.isRising = isRising
    this.silentUntil = silentUntil
  }
}

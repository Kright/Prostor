package me.kright.prostor.sound.mixing

/** Where some effects give way to others, those that leave and those that come get the same input, side by side. */
private[mixing] enum EffectSide derives CanEqual {
  case Alone, Leaving, Coming
}

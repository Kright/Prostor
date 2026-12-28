package me.kright.prostor.acoustics

/** By what a player hears. No system tells it: ask them, or decide for them. */
enum Ears derives CanEqual {
  /** one speaker at each ear: the head is ours to make */
  case Headphones
  /** the head is their own, and a second one before it colours the sound: plain stereo */
  case Speakers
}

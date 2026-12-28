package me.kright.prostor.sound

/** How a sound that has come from its place gets to two ears. [[TwoSpeakers]] is the plain one. */
trait SoundSpace {
  /** On the thread of the mixer, so it allocates nothing and waits for nothing: adds `heard.samples` to `heard.left` and `heard.right`.
   * After a sound has ended come [[SpaceBlock.ringBlocks]] blocks of silence, for what it still rings. */
  def hear(heard: SpaceBlock): Unit

  /** What the place answers by itself, as an echo: once a block, after all sounds, and on for as long as nothing is paused.
   *
   * @return whether it has added anything to `listener.left` and `listener.right` */
  def answer(listener: SpaceListener): Boolean = false
}

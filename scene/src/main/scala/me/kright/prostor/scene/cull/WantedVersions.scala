package me.kright.prostor.scene.cull

import me.kright.prostor.glsl.PackedBits

import java.lang.foreign.{MemorySegment, ValueLayout}

/** What the choice of versions tells a [[me.kright.prostor.scene.ReadyVersions]] of the things within its `metres`, in `Int`s: how many there are; how many versions
 * they have, two in the middle of a switch; how many wanted ones are not made; the first [[WantedVersions.mostMissing]] of those. One that holds things back in another version is
 * among them as such, and may be there once more as one that is wanted ahead. */
private[prostor] object WantedVersions {
  inline val thingsWord = 0
  inline val drawnWord = 1
  inline val missingWord = 2
  inline val headerWords = 3
  /** the rest is told once these are made */
  inline val mostMissing = 1024
  inline val words = headerWords + mostMissing

  /** Of a version drawn or only wanted at the time t the stamp is t times this, one more if it holds things back. */
  inline val stampsATime = 2

  val version: PackedBits = PackedBits("a wanted version", shift = 0, count = 20)
  val holding: PackedBits = PackedBits("whether things are drawn in another one meanwhile", shift = 20, count = 1)

  def things(told: MemorySegment): Int = told.getAtIndex(ValueLayout.JAVA_INT, thingsWord)

  def drawn(told: MemorySegment): Int = told.getAtIndex(ValueLayout.JAVA_INT, drawnWord)

  /** those that are not among the first too */
  def missing(told: MemorySegment): Int = told.getAtIndex(ValueLayout.JAVA_INT, missingWord)

  def missing(told: MemorySegment, i: Int): Int = version.of(told.getAtIndex(ValueLayout.JAVA_INT, headerWords + i))

  /** things are drawn in another version because this one is not made */
  def isHolding(told: MemorySegment, i: Int): Boolean = holding.of(told.getAtIndex(ValueLayout.JAVA_INT, headerWords + i)) != 0
}

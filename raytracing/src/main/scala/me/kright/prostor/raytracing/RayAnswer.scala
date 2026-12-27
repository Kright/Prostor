package me.kright.prostor.raytracing

import java.lang.foreign.{MemorySegment, ValueLayout}

/** What the GPU says of the things around a viewpoint, in `Int`s: how many there are; how many of their versions have no structure; how many
 * things have one, of that version or of another; the first [[RayAnswer.mostMissing]] versions without. */
private[raytracing] object RayAnswer {
  inline val thingsWord = 0
  inline val missingWord = 1
  inline val instancesWord = 2
  inline val headerWords = 3
  /** the rest is asked for once these are built */
  inline val mostMissing = 1024
  inline val words = headerWords + mostMissing

  def things(answer: MemorySegment): Int = answer.getAtIndex(ValueLayout.JAVA_INT, thingsWord)

  def missingCount(answer: MemorySegment): Int = Math.min(answer.getAtIndex(ValueLayout.JAVA_INT, missingWord), mostMissing)

  def missing(answer: MemorySegment, i: Int): Int = answer.getAtIndex(ValueLayout.JAVA_INT, headerWords + i)
}

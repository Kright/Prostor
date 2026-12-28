package me.kright.prostor.acoustics

import me.kright.prostor.acoustics.CStructs.*
import me.kright.prostor.sound.SoundBlock

import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout.{ADDRESS, JAVA_FLOAT, JAVA_INT}

/** A measured head and what it remembers of each way, in Steam Audio. After it is made nothing is allocated here; one thread at a time. */
private[acoustics] final class PhononHead(context: PhononContext, ways: Int) extends AutoCloseable {
  /** what the ears have got by the last [[turn]] */
  val left, right: Array[Float] = new Array[Float](SoundBlock.frames)

  import context.{arena, audio, create, release}

  private val hrtf = {
    val settings = arena.allocate(hrtfSettings)
    settings.set(JAVA_FLOAT, hrtfSettings.offset("volume"), PhononHead.volume)
    create("head", target => PhononLibrary.hrtfCreate.invokeExact(context.handle, audio, settings, target): Int)
  }
  private val effects = {
    val settings = arena.allocate(binauralSettings)
    settings.set(ADDRESS, binauralSettings.offset("hrtf"), hrtf)
    Array.fill(ways)(create("effect", target => PhononLibrary.binauralCreate.invokeExact(context.handle, audio, settings, target): Int))
  }

  private val params = arena.allocate(binauralParams)
  params.set(ADDRESS, binauralParams.offset("hrtf"), hrtf)
  private val interpolation = binauralParams.offset("interpolation")
  private val spatialBlend = binauralParams.offset("spatialBlend")
  private val in, outLeft, outRight = context.channel()
  private val inBuffer = context.buffer(in)
  private val outBuffer = context.buffer(outLeft, outRight)

  /** nothing of the way rings on */
  def reset(way: Int): Unit = PhononLibrary.binauralReset.invokeExact(effects(way)): Unit

  /** A block goes through the head and comes 64 samples late into [[left]] and [[right]].
   *
   * @param x         to the left, y up, z ahead; one long
   * @param isNearest the nearest measured direction in place of four; only with `share` 1
   * @param share     of the head: 0 lets the sound through to both ears as it is */
  def turn(way: Int, samples: Array[Float], x: Double, y: Double, z: Double, isNearest: Boolean, share: Double): Unit = {
    MemorySegment.copy(samples, 0, in, JAVA_FLOAT, 0, SoundBlock.frames)
    // there x is to the right and z behind
    params.set(JAVA_FLOAT, 0, -x.toFloat)
    params.set(JAVA_FLOAT, 4, y.toFloat)
    params.set(JAVA_FLOAT, 8, -z.toFloat)
    params.set(JAVA_INT, interpolation, if (isNearest) PhononHead.nearest else PhononHead.bilinear)
    params.set(JAVA_FLOAT, spatialBlend, share.toFloat)
    val _ = PhononLibrary.binauralApply.invokeExact(effects(way), params, inBuffer, outBuffer): Int
    MemorySegment.copy(outLeft, JAVA_FLOAT, 0, left, 0, SoundBlock.frames)
    MemorySegment.copy(outRight, JAVA_FLOAT, 0, right, 0, SoundBlock.frames)
  }

  def close(): Unit = {
    for (effect <- effects) release(PhononLibrary.binauralRelease, effect)
    release(PhononLibrary.hrtfRelease, hrtf)
  }
}


private[acoustics] object PhononHead {
  inline val nearest = 0
  inline val bilinear = 1
  /** With it the power at both ears together, 100 Hz to 10 kHz, each octave alike, is on the mean of all directions twice that of the sound. */
  private inline val volume = 0.952f
}

package me.kright.prostor.acoustics

import me.kright.prostor.acoustics.CStructs.*
import me.kright.prostor.sound.SoundBlock

import java.lang.foreign.ValueLayout.{JAVA_FLOAT, JAVA_INT}
import java.lang.foreign.{MemoryLayout, MemorySegment}

/** Folds what sounds at a place with the response of it, in Steam Audio. One thread at a time, that of the mixer.
 *
 * @param params where the response lies, as its source tells */
private[acoustics] final class PhononEcho(context: PhononContext, params: MemorySegment, samples: Int) extends AutoCloseable {
  /** what comes from each of [[PhononEcho.directions]] */
  val channels: Array[Array[Float]] = Array.fill(PhononEcho.directions)(new Array[Float](SoundBlock.frames))

  private val effect = {
    val settings = context.arena.allocate(echoSettings)
    settings.set(JAVA_INT, echoSettings.offset("irSize"), samples)
    settings.set(JAVA_INT, echoSettings.offset("numChannels"), PhononEcho.directions)
    context.create("echo", target => PhononLibrary.echoCreate.invokeExact(context.handle, context.audio, settings, target): Int)
  }
  private val in = context.channel()
  private val outs = Array.fill(PhononEcho.directions)(context.channel())
  private val inBuffer = context.buffer(in)
  private val outBuffer = context.buffer(outs*)

  /** nothing rings on, and the response is that of the next run */
  def reset(): Unit = PhononLibrary.echoReset.invokeExact(effect): Unit

  def fold(input: Array[Float]): Unit = {
    MemorySegment.copy(input, 0, in, JAVA_FLOAT, 0, SoundBlock.frames)
    val _ = PhononLibrary.echoApply.invokeExact(effect, params, inBuffer, outBuffer, MemorySegment.NULL): Int
    var i = 0
    while (i < outs.length) {
      MemorySegment.copy(outs(i), JAVA_FLOAT, 0, channels(i), 0, SoundBlock.frames)
      i += 1
    }
  }

  def close(): Unit = context.release(PhononLibrary.echoRelease, effect)
}


private[acoustics] object PhononEcho {
  /** Of the world, not of the head: the corners of a tetrahedron. The patched library makes a channel for each. */
  inline val directions = 4
  private val one = Math.sqrt(1.0 / 3)
  val xs: Array[Double] = Array(one, one, -one, -one)
  val ys: Array[Double] = Array(one, -one, one, -one)
  val zs: Array[Double] = Array(one, -one, -one, one)
}

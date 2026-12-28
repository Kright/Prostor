package me.kright.prostor.acoustics

import me.kright.prostor.acoustics.CStructs.*
import me.kright.prostor.sound.SoundBlock

import java.lang.foreign.ValueLayout.{ADDRESS, JAVA_FLOAT, JAVA_INT}
import java.lang.foreign.{Arena, MemorySegment}
import java.lang.invoke.MethodHandle

/** What all else of Steam Audio is made with, and the memory that its calls read; it goes last. */
private[acoustics] final class PhononContext extends AutoCloseable {
  val arena: Arena = Arena.ofShared()
  val audio: MemorySegment = arena.allocate(audioSettings)
  audio.set(JAVA_INT, audioSettings.offset("samplingRate"), SoundBlock.rate)
  audio.set(JAVA_INT, audioSettings.offset("frameSize"), SoundBlock.frames)

  val handle: MemorySegment = {
    val settings = arena.allocate(contextSettings)
    settings.set(JAVA_INT, contextSettings.offset("version"), PhononLibrary.version)
    // it takes less where the processor has less
    settings.set(JAVA_INT, contextSettings.offset("simdLevel"), PhononContext.avx2)
    create("context", target => PhononLibrary.contextCreate.invokeExact(settings, target): Int)
  }

  /** of channels of a block each */
  def buffer(channels: MemorySegment*): MemorySegment = {
    val data = arena.allocate(ADDRESS, channels.size.toLong)
    for ((channel, i) <- channels.zipWithIndex) data.setAtIndex(ADDRESS, i, channel)
    val made = arena.allocate(audioBuffer)
    made.set(JAVA_INT, audioBuffer.offset("numChannels"), channels.size)
    made.set(JAVA_INT, audioBuffer.offset("numSamples"), SoundBlock.frames)
    made.set(ADDRESS, audioBuffer.offset("data"), data)
    made
  }

  def channel(): MemorySegment = arena.allocate(JAVA_FLOAT, SoundBlock.frames.toLong)

  def create(what: String, make: MemorySegment => Int): MemorySegment = PhononContext.create(arena, what, make)

  /** it takes a pointer to the handle */
  def release(call: MethodHandle, handle: MemorySegment): Unit = {
    val own = Arena.ofConfined()
    try {
      val target = own.allocate(ADDRESS)
      target.set(ADDRESS, 0, handle)
      call.invokeExact(target): Unit
    } finally own.close()
  }

  def close(): Unit = {
    release(PhononLibrary.contextRelease, handle)
    arena.close()
  }
}


private[acoustics] object PhononContext {
  inline val avx2 = 3

  def create(arena: Arena, what: String, make: MemorySegment => Int): MemorySegment = {
    val target = arena.allocate(ADDRESS)
    val status = make(target)
    if (status != 0) throw new IllegalStateException(s"Steam Audio has made no $what: error $status")
    target.get(ADDRESS, 0)
  }
}

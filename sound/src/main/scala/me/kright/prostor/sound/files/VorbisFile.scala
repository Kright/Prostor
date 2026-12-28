package me.kright.prostor.sound.files

import me.kright.prostor.natives.LwjglNatives
import me.kright.prostor.sound.SoundDecoder
import org.lwjgl.stb.STBVorbis.*
import org.lwjgl.stb.{STBVorbis, STBVorbisAlloc, STBVorbisInfo}
import org.lwjgl.system.MemoryStack

import java.lang.foreign.{Arena, MemorySegment}
import java.lang.ref.Reference
import scala.util.Using

/** Vorbis in OGG, by stb. All it needs is given to it here and goes with this object, so there is nothing to close. */
private[files] final class VorbisFile(bytes: Array[Byte], name: String) extends SoundDecoder {
  LwjglNatives.load("lwjgl-stb", classOf[STBVorbis])

  private val arena = Arena.ofAuto()
  private val file: MemorySegment = {
    val length = OggPages.wholeBytes(bytes, name)
    arena.allocate(length).copyFrom(MemorySegment.ofArray(bytes).asSlice(0, length))
  }
  /** stb works in it and asks for nothing else */
  private var work: MemorySegment = MemorySegment.NULL
  private val decoder = open()
  val (channels: Int, rate: Int) = Using.resource(MemoryStack.stackPush()) { stack =>
    val info = stb_vorbis_get_info(decoder, STBVorbisInfo.malloc(stack))
    (info.channels, info.sample_rate)
  }

  def read(samples: Array[Float]): Int = {
    val frames = stb_vorbis_get_samples_float_interleaved(decoder, channels, samples)
    Reference.reachabilityFence(this)
    frames
  }

  def rewind(): Unit = {
    stb_vorbis_seek_start(decoder)
    Reference.reachabilityFence(this)
  }

  private def open(): Long = Using.resource(MemoryStack.stackPush()) { stack =>
    val error = stack.mallocInt(1)
    var size = 1 << 18
    var made = 0L
    while (made == 0) {
      work = arena.allocate(size, 16)
      made = stb_vorbis_open_memory(file.asByteBuffer, error, STBVorbisAlloc.malloc(stack).alloc_buffer(work.asByteBuffer))
      if (made == 0 && (error.get(0) != VORBIS_outofmem || size >= VorbisFile.mostWork)) throw new IllegalArgumentException(s"$name is not a Vorbis that stb reads, its error ${error.get(0)}")
      size *= 2
    }
    made
  }
}


private[files] object VorbisFile {
  inline val mostWork = 1 << 24
}

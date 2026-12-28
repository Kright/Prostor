package me.kright.prostor.sound.device

import me.kright.gametools.util.withLock
import me.kright.prostor.sound.SoundBlock
import org.lwjgl.sdl.SDLAudio.*
import org.lwjgl.sdl.SDLError.SDL_GetError
import org.lwjgl.sdl.SDLHints.*
import org.lwjgl.sdl.SDLInit.{SDL_INIT_AUDIO, SDL_InitSubSystem, SDL_QuitSubSystem}
import org.lwjgl.sdl.SDLStdinc.SDL_free
import org.lwjgl.sdl.SDL_AudioSpec
import org.lwjgl.system.MemoryStack

import java.lang.foreign.{Arena, MemorySegment, ValueLayout}
import java.util.concurrent.locks.ReentrantLock
import scala.util.Using

/** A sound card that is open, and the queue before it. It never calls Java. For one thread.
 *
 * @param stream of SDL; it changes the rate and the channels to those of the card
 * @param period samples that the card takes at once */
private[sound] final class SdlSpeaker private(val stream: Long, val period: Int) extends AutoCloseable {
  private val arena = Arena.ofConfined()
  private val bytes = arena.allocate(2 * SoundBlock.frames * 4L, 4)

  /** samples that wait for the card */
  def queued: Int = SDL_GetAudioStreamQueued(stream) / 8

  /** left, right, left, right, …
   *
   * @return whether SDL has taken them */
  def put(samples: Array[Float]): Boolean = {
    MemorySegment.copy(samples, 0, bytes, ValueLayout.JAVA_FLOAT, 0, samples.length)
    nSDL_PutAudioStreamData(stream, bytes.address, bytes.byteSize.toInt)
  }

  /** it is open and still, so that it begins with a full queue */
  def start(): Unit = SDL_ResumeAudioStreamDevice(stream)

  def close(): Unit = {
    SdlSpeaker.lock.withLock {
      SDL_DestroyAudioStream(stream)
      SDL_QuitSubSystem(SDL_INIT_AUDIO)
    }
    arena.close()
  }
}


private[sound] object SdlSpeaker {
  /** SDL counts who has begun it, but by a plain number: two threads at once end it under one another */
  private val lock = new ReentrantLock

  /** @param driver of SDL; empty for the one it chooses
   * @param name   of a card; empty for the usual one, which SDL follows when it changes
   * @throws IllegalStateException in the words of SDL */
  def open(driver: String, name: String): SdlSpeaker = withAudio(driver, isKept = true) {
    val device = if (name.isEmpty) SDL_AUDIO_DEVICE_DEFAULT_PLAYBACK else
      cards().find(_._2 == name).map(_._1).getOrElse(throw new IllegalStateException(s"there is no sound card \"$name\" now"))
    Using.resource(MemoryStack.stackPush()) { stack =>
      val spec = SDL_AudioSpec.malloc(stack).format(SDL_AUDIO_F32).channels(2).freq(SoundBlock.rate)
      val stream = SDL_OpenAudioDeviceStream(device, spec, null, 0L)
      if (stream == 0) throw new IllegalStateException(SDL_GetError())
      val frames = stack.ints(0)
      val isTold = SDL_GetAudioDeviceFormat(SDL_GetAudioStreamDevice(stream), spec, frames)
      val period = if (isTold && spec.freq > 0) Math.ceil(frames.get(0).toDouble * SoundBlock.rate / spec.freq).toInt else 0
      new SdlSpeaker(stream, Math.max(period, SoundBlock.frames))
    }
  }

  def names(driver: String): Vector[String] = withAudio(driver, isKept = false)(cards().map(_._2))

  private def cards(): Vector[(Int, String)] = {
    val ids = SDL_GetAudioPlaybackDevices()
    if (ids == null) return Vector.empty
    try Vector.tabulate(ids.remaining)(i => ids.get(i)).map(id => (id, String.valueOf(SDL_GetAudioDeviceName(id)))) finally SDL_free(ids)
  }

  /** @param isKept whether SDL stays begun after `action`, for a [[close]] to end it */
  private def withAudio[T](driver: String, isKept: Boolean)(action: => T): T = lock.withLock {
    if (driver.nonEmpty) SDL_SetHint(SDL_HINT_AUDIO_DRIVER, driver)
    SDL_SetHint(SDL_HINT_AUDIO_DEVICE_SAMPLE_FRAMES, SoundBlock.frames.toString)
    // Ctrl+C belongs to Java
    SDL_SetHint(SDL_HINT_NO_SIGNAL_HANDLERS, "1")
    val hasBegun = SDL_InitSubSystem(SDL_INIT_AUDIO)
    // it is read as SDL begins, and is of the whole program: the next one may want another
    if (driver.nonEmpty) SDL_ResetHint(SDL_HINT_AUDIO_DRIVER)
    if (!hasBegun) throw new IllegalStateException(SDL_GetError())
    var isDone = false
    try {
      if (driver.nonEmpty && SDL_GetCurrentAudioDriver() != driver) throw new IllegalStateException(s"SDL plays by ${SDL_GetCurrentAudioDriver()} and not by $driver: another part of the program has begun it")
      val result = action
      isDone = true
      result
    } finally if (!isKept || !isDone) SDL_QuitSubSystem(SDL_INIT_AUDIO)
  }
}

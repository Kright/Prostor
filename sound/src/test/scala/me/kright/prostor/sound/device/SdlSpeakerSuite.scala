package me.kright.prostor.sound.device

import me.kright.prostor.natives.LwjglNatives
import me.kright.prostor.sound.SoundBlock
import org.lwjgl.sdl.SDLAudio.*
import org.lwjgl.sdl.SDLInit.{SDL_INIT_AUDIO, SDL_InitSubSystem}
import org.lwjgl.sdl.{SDLAudio, SDL_AudioSpec}
import org.lwjgl.system.MemoryStack
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** The queue of SDL before a card, and the card is the suite: it takes when it likes. */
class SdlSpeakerSuite extends AnyFunSuite {
  private val frames = SoundBlock.frames
  private val hertz = 500

  private def sample(i: Int): Float = (0.3 * Math.sin(2 * Math.PI * hertz * i / SoundBlock.rate)).toFloat

  private def block(number: Int): Array[Float] = Array.tabulate(2 * frames)(i => sample(number * frames + i / 2))

  private def withSpeaker[T](rate: Int)(body: SdlSpeaker => T): T = {
    LwjglNatives.load("lwjgl-sdl", classOf[SDLAudio])
    Using.resource(MemoryStack.stackPush()) { stack =>
      assert(SDL_InitSubSystem(SDL_INIT_AUDIO))
      val ours = SDL_AudioSpec.malloc(stack).format(SDL_AUDIO_F32).channels(2).freq(SoundBlock.rate)
      val ofCard = SDL_AudioSpec.malloc(stack).format(SDL_AUDIO_F32).channels(2).freq(rate)
      Using.resource(new SdlSpeaker(SDL_CreateAudioStream(ours, ofCard), frames))(body)
    }
  }

  /** what a card hears that takes so many samples, of the left ear, with silence where there are none */
  private def take(speaker: SdlSpeaker, count: Int): Array[Float] = Using.resource(MemoryStack.stackPush()) { stack =>
    val bytes = stack.calloc(8 * count)
    SDL_GetAudioStreamData(speaker.stream, bytes)
    Array.tabulate(count)(i => bytes.getFloat(8 * i))
  }

  private def bend(samples: Array[Float], rate: Int): Double =
    samples.sliding(3).map(three => Math.abs(three(0).toDouble - 2 * three(1) + three(2))).max / (0.3 * Math.pow(2 * Math.PI * hertz / rate, 2))

  test("while blocks come in time a card hears them to the bit, but for the first that rises, and nothing of their ends, however few wait and whatever it takes at once") {
    for (taken <- Seq(256, 100, 512); waiting <- Seq(1, 3, 14)) withSpeaker(SoundBlock.rate) { speaker =>
      val heard = new ArrayBuffer[Float]
      var number = 0
      while (heard.length < 100_000) {
        while (speaker.queued < Math.max(taken, waiting * frames)) {
          assert(speaker.put(block(number)))
          number += 1
        }
        heard ++= take(speaker, taken)
      }
      assert(heard.indices.drop(frames).forall(i => heard(i) == sample(i)), s"$taken at once, $waiting blocks wait")
    }
  }

  test("a queue that runs dry falls to silence, and the next block rises and goes on where the last had ended, at any rate of the card") {
    for (rate <- Seq(48_000, 44_100); late <- Seq(8, 256, 300, 1000)) withSpeaker(rate) { speaker =>
      for (number <- 0 until 3) speaker.put(block(number))
      val first = take(speaker, 3 * frames * rate / SoundBlock.rate + late)
      assert(speaker.queued < 0)
      for (number <- 3 until 6) speaker.put(block(number))
      assert(speaker.queued >= 3 * frames)
      val heard = first ++ take(speaker, 3 * frames)
      assert(bend(heard, rate) < 3, s"$rate Hz, $late samples late")
      assert(heard.takeRight(200).map(Math.abs).max > 0.29)
    }
  }
}

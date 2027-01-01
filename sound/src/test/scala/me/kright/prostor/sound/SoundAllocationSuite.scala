package me.kright.prostor.sound

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.sound.Tones.*
import me.kright.prostor.sound.device.{SdlSpeaker, SoundReserve}
import me.kright.prostor.vulkan.struct.ThreadAllocations
import org.lwjgl.sdl.SDLAudio.SDL_GetAudioStreamData
import org.lwjgl.system.MemoryUtil
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq
import scala.util.Using

class SoundAllocationSuite extends AnyFunSuite {
  test("1000 blocks and the frames beside them leave no garbage: moving sources, more than are heard, a stream that is held and let go on, effects") {
    val sound = new SoundWorld
    val clip = tone(500)
    val sources = Array.tabulate(200)(i => sound.play(clip, Pga3dPoint(i, 0, 5), levelDb = 80, isLooped = true))
    val places = Array.tabulate(sources.length, 64)((i, k) => Pga3dPoint(i + 0.2 * Math.abs(k - 32), 0, 5))
    sound.add(new SoundSource(new Motor, Pga3dPoint(0, 0, 3), levelDb = 90))
    val music = sound.playFlat(SoundStream.of(getClass.getResourceAsStream("two-tones.ogg").nn.readAllBytes, "two-tones.ogg"), isLooped = true)
    sound.outside.effects = ArraySeq(new LowPass(5000), new Compressor())
    for (source <- sources) source.directivity = Directivity.pipe
    val (tables, mixer) = sound.attach(isRecorded = true)
    val out = new Array[Float](2 * SoundBlock.frames)
    val stream = sound.streams(0).stream.nn
    var frame = 0
    var seconds = 0.0

    def frames(count: Int): Long = {
      val before = ThreadAllocations.total()
      var i = 0
      while (i < count) {
        tables.recorded = frame / 62.5
        var k = 0
        while (k < sources.length) {
          sources(k).place = places(k)(frame % 64)
          k += 1
        }
        music.isHeld = frame % 40 > 30
        seconds += music.heardSeconds
        sound.next(1 / 62.5, still)
        stream.fill()
        k = 0
        while (k < 3) {
          mixer.mix(frame / 62.5 + (k + 1) * SoundBlock.seconds, out)
          k += 1
        }
        frame += 1
        i += 1
      }
      ThreadAllocations.total() - before
    }

    frames(3000)
    val garbage = Seq.fill(5)(frames(333)).min
    assert(garbage == 0 && seconds > 0)
  }

  test("effects that are replaced, moved and taken away and buses that go elsewhere leave no garbage, and buses that come and are closed none on the thread of the mixer") {
    val sound = new SoundWorld
    val buses = ArraySeq.tabulate(4)(i => new SoundBus(s"bus$i", sound.outside))
    val clip = tone(500)
    for (bus <- buses) sound.playFlat(clip, bus, gain = 0.1, isLooped = true)
    val (low, other) = (new LowPass(5000), new LowPass(4000))
    val chains = ArraySeq[ArraySeq[SoundEffect]](ArraySeq(low, new Compressor()), ArraySeq(low, new Compressor()), ArraySeq(other), ArraySeq(new Compressor(), other), ArraySeq.empty)
    val (tables, mixer) = sound.attach(isRecorded = true)
    val out = new Array[Float](2 * SoundBlock.frames)
    var frame = 0

    def frames(count: Int, areMade: Boolean): (next: Long, mixer: Long) = {
      var (next, mixed) = (0L, 0L)
      for (_ <- 0 until count) {
        tables.recorded = frame / 62.5
        if (areMade && frame % 5 == 0) {
          val made = new SoundBus("made", buses(3))
          sound.playFlat(clip, made, gain = 0.1)
          made.effects = ArraySeq(new LowPass(3000))
          made.close()
        }
        buses(0).effects = chains(frame / 2 % chains.length)
        buses(1).parent = if (frame % 14 < 7) buses(2) else sound.flat
        next += ThreadAllocations.during(sound.next(1 / 62.5, still))
        mixed += ThreadAllocations.during {
          var k = 0
          while (k < 3) {
            mixer.mix(frame / 62.5 + (k + 1) * SoundBlock.seconds, out)
            k += 1
          }
        }
        frame += 1
      }
      (next = next, mixer = mixed)
    }

    for (_ <- 0 until 10) frames(1000, areMade = false)
    assert(Seq.fill(5)(frames(333, areMade = false)).map(it => it.next + it.mixer).min == 0)
    for (_ <- 0 until 10) frames(300, areMade = true)
    assert(Seq.fill(5)(frames(333, areMade = true).mixer).min == 0)
  }

  test("the queue before a card leaves no garbage, also where it runs dry and as it grows") {
    val taken = MemoryUtil.memAlloc(8 * SoundBlock.frames * 4)
    val block = new Array[Float](2 * SoundBlock.frames)
    val reserve = new SoundReserve
    var blocks = 0L
    val garbage = try Using.resource(SdlSpeaker.open("dummy", "")) { speaker =>
      def run(): Long = {
        val before = ThreadAllocations.total()
        var i = 0
        while (i < 20_000) {
          speaker.put(block)
          if (i % 4 == 3) SDL_GetAudioStreamData(speaker.stream, taken)
          if (i % 100 == 99) SDL_GetAudioStreamData(speaker.stream, taken)
          blocks += reserve.next(0.003, if (i % 1000 == 0) 0.02 else 0)
          i += 1
        }
        ThreadAllocations.total() - before
      }
      for (_ <- 0 until 5) run()
      Seq.fill(5)(run()).min
    } finally MemoryUtil.memFree(taken)
    assert(garbage == 0 && blocks > 0)
  }

  test("the bricks of a voice leave no garbage") {
    val (pipe, noise, train, wool) = (new Resonator(300, 1), new NoiseBand(900, 2, seed = 1), PulseTrain.even(ArraySeq(1.0, 0.9), seed = 2), new Silencer(2000))
    var sum = 0.0
    def run(): Long = {
      val before = ThreadAllocations.total()
      var i = 0
      while (i < 200_000) {
        if (i % 256 == 0) {
          pipe.tune(300 + i % 100, 1)
          noise.tune(900 + i % 100, 2)
          wool.tune(2000 + i % 100)
        }
        sum += pipe.next(train.next(0.001)) * wool.next(noise.next())
        i += 1
      }
      ThreadAllocations.total() - before
    }
    for (_ <- 0 until 10) run()
    assert(Seq.fill(5)(run()).min == 0 && sum.isFinite)
  }
}

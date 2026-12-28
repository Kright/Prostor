package me.kright.prostor.sound

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.sound.Tones.*
import me.kright.prostor.vulkan.struct.ThreadAllocations
import org.scalatest.funsuite.AnyFunSuite

import scala.collection.immutable.ArraySeq

class SoundAllocationSuite extends AnyFunSuite {
  test("1000 blocks and the frames beside them leave no garbage: moving sources, more than are heard, a stream, effects") {
    val sound = new SoundWorld
    val clip = tone(500)
    val sources = Array.tabulate(200)(i => sound.play(clip, Pga3dPoint(i, 0, 5), levelDb = 80, isLooped = true))
    val places = Array.tabulate(sources.length, 64)((i, k) => Pga3dPoint(i + 0.2 * Math.abs(k - 32), 0, 5))
    sound.add(new SoundSource(new Motor, Pga3dPoint(0, 0, 3), levelDb = 90))
    sound.playFlat(SoundStream.of(getClass.getResourceAsStream("two-tones.ogg").nn.readAllBytes, "two-tones.ogg"), isLooped = true)
    sound.outside.effects = ArraySeq(new LowPass(5000), new Compressor())
    for (source <- sources) source.directivity = Directivity.pipe
    val (tables, mixer) = sound.attach(isRecorded = true)
    val out = new Array[Float](2 * SoundBlock.frames)
    val stream = sound.streams(0).stream.nn
    var frame = 0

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
    assert(garbage == 0)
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

package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.model.Placement
import me.kright.prostor.sound.*
import me.kright.prostor.sound.Tones.*
import me.kright.prostor.vulkan.struct.ThreadAllocations
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Using

class AcousticAllocationSuite extends AnyFunSuite {
  for (quality <- Seq(AcousticQuality.Light, AcousticQuality.Usual); place <- Seq("in a field", "in a town", "in a tunnel")) test(s"$quality $place: 1000 blocks through the head leave no garbage, ears and the bus of the walls that change in it too") {
    Using.resource(new AcousticWorld(quality, Ears.Headphones)) { acoustics =>
      if (place == "in a tunnel") Built.tunnel(width = 10, height = 5, length = 200).foreach(acoustics.add(_))
      if (place == "in a town") {
        acoustics.add(Built.town, Placement.at(0, -1.7, 0))
        acoustics.addMoving(Pga3dAABB(Pga3dPoint(10, -1, 2), Pga3dPoint(14, 1, 3)), AcousticMaterial.steel)
      }
      val sound = new SoundWorld
      sound.space = acoustics
      val walls = new SoundBus("walls", sound.outside)
      val clip = tone(500)
      val sources = Array.tabulate(40)(i => sound.play(clip, Pga3dPoint(i, 0, 5), levelDb = 80, isLooped = true))
      val places = Array.tabulate(sources.length, 64)((i, k) => Pga3dPoint(i + 0.2 * Math.abs(k - 32), 0, 5))
      val mixer = new MixerByHand(sound, isRecorded = false)
      var frame = 0

      def frames(count: Int): Long = {
        val before = ThreadAllocations.total()
        var i = 0
        while (i < count) {
          var k = 0
          while (k < sources.length) {
            sources(k).place = places(k)(frame % 64)
            k += 1
          }
          if (frame % 50 == 0) acoustics.ears = if (frame % 200 == 0) Ears.Speakers else Ears.Headphones
          if (frame % 20 == 0) sound.echoBus = if (frame % 40 == 0) walls else sound.outside
          mixer.frame(still, blocks = 3)
          frame += 1
          i += 1
        }
        ThreadAllocations.total() - before
      }

      // the same loop again and again: HotSpot compiles a long one otherwise than one that is called
      for (_ <- 0 until 30) frames(333)
      val garbage = Seq.fill(5)(frames(333)).min
      assert(garbage == 0)
    }
  }
}

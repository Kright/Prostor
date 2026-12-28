package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.model.*
import me.kright.prostor.sound.*
import me.kright.prostor.sound.Tones.still
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** The examples of `acoustics/README.md`. */
class AcousticsReadmeSuite extends AnyFunSuite {
  test("a bee at the left ear is heard there, and as loud by speakers") {
    val sound = new SoundWorld
    val random = new java.util.Random(1)
    val buzz = SoundClip.of(seconds = 1)(_ => 0.2 * random.nextGaussian())

    val acoustics = new AcousticWorld(AcousticQuality.Usual, ears = Ears.Headphones)
    sound.space = acoustics

    val bee = sound.play(buzz, Pga3dPoint(3, 0, 0), levelDb = 80, isLooped = true)
    val heard = SoundRecording.of(sound, frames = 60, dt = 1.0 / 60)((_, dt) => sound.next(dt, still))
    def loud(ear: Array[Float]): Double = ear.map(sample => sample.toDouble * sample).sum
    assert(loud(heard.left) > 4 * loud(heard.right))

    for (hasHeadphones <- Seq(false, true)) {
      acoustics.ears = if (hasHeadphones) Ears.Headphones else Ears.Speakers
      val again = SoundRecording.of(sound, frames = 60, dt = 1.0 / 60)((_, dt) => sound.next(dt, still))
      assert(Math.abs(again.levelDb(0.2, 0.9) - heard.levelDb(0.2, 0.9)) < 3)
    }
    bee.stop()
    acoustics.close()
  }

  test("a lorry drives between, and houses echo") {
    given Arena = Arena.global()
    val town = new Model(Node("houses", parts = ArraySeq(MeshPart(SolidMesh.box("house", -20, 0, -20, 20, 8, -10), Material("palisade")))))
    val lorryBox = Pga3dAABB(Pga3dPoint(-5, 0, -1), Pga3dPoint(5, 3, 1))
    val lorryPose = Placement.at(0, 0, 5).pose
    val sound = new SoundWorld
    Using.resource(new AcousticWorld(AcousticQuality.Usual, ears = Ears.Speakers)) { acoustics =>
      sound.space = acoustics
      val houses = acoustics.add(AcousticMesh.of(town))
      val lorry = acoustics.addMoving(lorryBox, AcousticMaterial.steel, name = "a lorry")
      val fort = AcousticMesh.of(town, materialOf = material => if (material.name == "palisade") AcousticMaterial.wood else AcousticMaterial.of(material))
      assert(fort.parts(0).material == AcousticMaterial.wood && houses.mesh.parts(0).material == AcousticMaterial.plaster)

      val horn = sound.play(SoundClip.of(1)(t => Math.sin(3000 * t)), Pga3dPoint(0, 1, 10), levelDb = 90, isLooped = true)
      lorry.move(lorryPose)
      SoundRecording.of(sound, frames = 30, dt = 1.0 / 60)((_, dt) => sound.next(dt, Placement.at(0, 1.7, 0).pose))
      assert("a lorry".equals(horn.behind) && horn.passing < 0.02)
    }
  }
}

package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.model.{Placement, SolidMesh}
import me.kright.prostor.sound.*
import me.kright.prostor.sound.Tones.still

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Walls, and what is heard among them, for the suites. */
object Built {
  private given Arena = Arena.global()

  def box(name: String, material: AcousticMaterial, from: Pga3dPoint, to: Pga3dPoint): AcousticMesh =
    new AcousticMesh(name, ArraySeq(AcousticPart(SolidMesh.box(name, Pga3dAABB(from, to)), material)))

  /** flat and large, its front up */
  def ground(material: AcousticMaterial, y: Double): AcousticMesh = box("ground", material, Pga3dPoint(-300, y - 1, -300), Pga3dPoint(300, y, 300))

  /** along z, its floor 1.7 m under the origin, its ends open: a road in it leads into a field of asphalt */
  def tunnel(width: Double, height: Double, length: Double, wall: AcousticMaterial = AcousticMaterial.concrete): Seq[AcousticMesh] = {
    val (side, roof, end) = (width / 2, height - 1.7, length / 2)
    Seq(ground(AcousticMaterial.asphalt, y = -1.7), box("left", wall, Pga3dPoint(side, -2, -end), Pga3dPoint(side + 1, roof + 1, end)),
      box("right", wall, Pga3dPoint(-side - 1, -2, -end), Pga3dPoint(-side, roof + 1, end)), box("roof", wall, Pga3dPoint(-side - 1, roof, -end), Pga3dPoint(side + 1, roof + 1, end)))
  }

  /** The same in all bands, and it lets nothing through. */
  def absorbing(share: Double, scattering: Double): AcousticMaterial = AcousticMaterial(AcousticBands(share, share, share), scattering, AcousticBands(0, 0, 0))

  /** Houses along streets on a ground of asphalt, 32 000 triangles on 400 m; two streets cross at the origin. */
  val town: AcousticMesh = {
    val houses = for (x <- -24 until 24; z <- -24 until 24 if x % 3 != 0 && z % 3 != 0) yield {
      val (fromX, fromZ) = (x * 8.0 - 3.5, z * 8.0 - 3.5)
      AcousticPart(SolidMesh.box("house", Pga3dAABB(Pga3dPoint(fromX, 0, fromZ), Pga3dPoint(fromX + 7, 6 + (x * 7 + z * 5) % 4, fromZ + 7))), AcousticMaterial.brick)
    }
    val ground = SolidMesh.faces("ground", ArraySeq.from(for (x <- -50 until 50; z <- -50 until 50) yield {
      ArraySeq((0, 0), (0, 1), (1, 1), (1, 0)).map((i, k) => Pga3dPoint((x + i) * 4.0, 0, (z + k) * 4.0))
    }))
    new AcousticMesh("houses", ArraySeq.from(houses) :+ AcousticPart(ground, AcousticMaterial.asphalt))
  }

  /** white noise, the same each time */
  def hiss(seconds: Double = 1): SoundClip = {
    val random = new java.util.Random(1)
    SoundClip.of(seconds)(_ => 0.2 * random.nextGaussian())
  }

  /** Half a millisecond of a tone, half a second after the start and then each second, so that echoes are known when it comes */
  def pulse(hertz: Double): SoundClip = SoundClip.of(1)(t => Math.exp(-Math.pow((t - 0.5) / 0.00025, 2)) * Math.sin(2 * Math.PI * hertz * t))

  /** @param build what stands there and sounds
   * @param loop each frame of 60 a second, before [[SoundWorld.next]] */
  def recorded(quality: AcousticQuality = AcousticQuality.Usual, ears: Ears = Ears.Speakers, frames: Int = 60, head: Pga3dMotor = still)
              (build: (SoundWorld, AcousticWorld) => Int => Unit): SoundRecording = {
    val sound = new SoundWorld
    // far from the limiter
    sound.fullScaleDb = 130
    Using.resource(new AcousticWorld(quality, ears)) { acoustics =>
      sound.space = acoustics
      val loop = build(sound, acoustics)
      SoundRecording.of(sound, frames, 1.0 / 60) { (i, dt) =>
        loop(i)
        sound.next(dt, head)
      }
    }
  }

  /** the rays alone, on this thread */
  def withRays[T](quality: AcousticQuality, meshes: Seq[AcousticMesh], place: Placement = Placement.id)(use: PhononSimulator => T): T = Using.resource(new PhononContext) { context =>
    Using.resource(new Walls(context)) { walls =>
      meshes.foreach(walls.add(_, place))
      walls.applyChanges()
      Using.resource(new PhononSimulator(context, walls, quality))(use)
    }
  }

  val nothing: Int => Unit = _ => ()

  /** of both ears */
  def energy(heard: SoundRecording, from: Double, to: Double): Double = Math.pow(10, heard.levelDb(from, to) / 10) * (to - from)

  def db(power: Double): Double = 10 * Math.log10(power)
}

package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.{LodByError, MirrorMaterial, Scene, TestShapes}
import me.kright.prostor.smoke.{Smoke, SmokeKind, SmokeSettings}
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.VulkanDevice

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A flat mirror 2 m before an eye that looks along z, over a floor, by day. */
class MirroredSmokeSuite extends GlslDeviceSuite {
  private val size = 200
  private val eye = Pga3dPoint(0, 1.5, 0)
  private val window = Pga3dViewWindow.symmetric(0.6, 1)
  private val sunlit = new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2000, 2000, 2000),
    DirectionalLight(Pga3dVector(0.5, 0.7, -0.4).normalizedByNorm, Illuminance(60_000, 58_000, 50_000)))

  /** @param puffs where smoke is
   *  @param hasMirror without it an eye behind the glass looks out of it
   *  @param seconds   the trail is laid in; the air moves it by a metre in two
   *  @param begins    of the camera without a mirror */
  private def drawn(puffs: ArraySeq[Pga3dPoint], hasMirror: Boolean, seconds: Double = 2, begins: Double = 2)(using device: VulkanDevice): HdrTestPixels = Using.resource(Arena.ofShared()) { arena =>
    given Arena = arena
    withScope { scope =>
      val smoke = new Smoke(sunlit)
      smoke.settings = SmokeSettings(castsShadow = false)
      smoke.wind = Pga3dVector.zero
      scope(new EnvironmentStack(smoke)).open(glsl)
      val scene = scope(new Scene(glsl, smoke, HdrPicture.formats(), new LodByError(pixels = 1)))
      def add(box: Pga3dAABB, material: Material): Unit = scene.add(scene.load(Model(SolidMesh.box("box", box), material)), Placement(Pga3dMotor.id))
      add(Pga3dAABB(Pga3dPoint(-60, -1, -60), Pga3dPoint(60, 0, 60)), Material("floor", baseColor = LinearColor(0.2, 0.2, 0.2), roughness = 1))
      if (hasMirror) {
        val glass = Model(TestShapes.wall(6), MirrorMaterial(Material("silver")))
        scene.add(scene.load(glass), Placement(Pga3dTranslator.addVector(Pga3dVector(0, 1.5, 2)).toMotor))
      }

      for (puff <- puffs) {
        val source = smoke.source(SmokeKind.tyre.copy(rise = 0))
        for (i <- 0 to 40) {
          source.emit(puff + Pga3dVector(0.1 * i, 0, 0), Pga3dVector.zero, amount = 12)
          smoke.advance(seconds / 40)
        }
      }

      val picture = scope(new HdrPicture("test", size, size))
      val room = scope(new HdrPicture("room", 2 * size, 2 * size))
      val camera = if (hasMirror) Camera(eye, Pga3dVector(0, 0, 1), Pga3dVector(0, 1, 0), window)
                   else Camera(eye + Pga3dVector(0, 0, 4), Pga3dVector(0, 0, -1), Pga3dVector(0, 1, 0), window, near = 2, begins)
      val viewpoint = Viewpoint(camera, picture)
      device.queue.run("test/mirror") { list =>
        val seen = scene.select(list, viewpoint)
        scene.mirrors.draw(list, seen, room)()
        val draws = scene.prepass(list, seen, picture)
        scene.opaque(list, draws)
        scene.blended(list, draws)
        picture.resolve(list)
      }
      HdrTestPixels.of(picture)
    }
  }

  private val betweenGlassAndImageOfEye = 3.5

  /** @param x of the mirror, where left and right are changed */
  private def meanDifference(mirror: HdrTestPixels, direct: HdrTestPixels): Double = {
    val pairs = for (y <- 10 until size - 10; x <- 10 until size - 10) yield (mirror.nits(x, y).g, direct.nits(size - 1 - x, y).g)
    pairs.map((a, b) => Math.abs(a - b)).sum / pairs.map(_._2).sum
  }

  deviceTest("a mirror shows the smoke behind the eye as a camera behind the glass does, before the floor and the sky, and none of that behind the glass") {
    val behind = ArraySeq(Pga3dPoint(-1.5, 0.8, -8), Pga3dPoint(-0.5, 2.2, -8), Pga3dPoint(-1, 1.2, -14))
    val clear = drawn(ArraySeq.empty, hasMirror = true)
    val direct = drawn(behind, hasMirror = false).save("smoke-direct")
    val mirror = drawn(behind, hasMirror = true).save("smoke-mirror")
    info(f"off by ${meanDifference(mirror, direct)}%.3f, without smoke by ${meanDifference(clear, direct)}%.3f")
    assert(meanDifference(mirror, direct) < 0.05 && meanDifference(clear, direct) > 0.15)

    val beyond = ArraySeq(Pga3dPoint(-2, 1.5, betweenGlassAndImageOfEye))
    val shown = drawn(beyond, hasMirror = true, seconds = 0.2)
    for (x <- 10 until size - 10; y <- 10 until size - 10) assert(Math.abs(shown.nits(x, y).g / clear.nits(x, y).g - 1) < 1e-3, s"$x $y")

    val fromTheGlass = drawn(beyond, hasMirror = false, seconds = 0.2)
    val fromTheImage = drawn(beyond, hasMirror = false, seconds = 0.2, begins = 0)
    val change = (for (y <- 10 until size - 10; x <- 10 until size - 10) yield Math.abs(fromTheImage.nits(x, y).g / fromTheGlass.nits(x, y).g - 1)).max
    info(f"on a way from the image of the eye that smoke changes up to $change%.3f")
    assert(change > 0.1)
  }
}

package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.light.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.{LodByError, Scene}
import me.kright.prostor.smoke.{Smoke, SmokeKind, SmokeSettings}
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A headlamp that stands in a layer of smoke 6 m high, by night from above. */
class LampInSmokeSuite extends GlslDeviceSuite {
  private val night = new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))
  /** 80 degrees wide, dark behind it */
  private val headlamp = Lamp(Beam.picture(way => 3e6 * Math.exp(-Math.pow(way.x / way.z / 0.4, 2)), width = 1.4, height = 0.68), LampColor.white, reach = 120)

  /** the light of the smoke, cd/m², by the metres ahead of the lamp and to its side */
  private def seenFrom(metres: Double, settings: SmokeSettings, at: Pga3dPoint, turn: Double)(using device: VulkanDevice): (Double, Double) => Double = Using.resource(Arena.ofShared()) { arena =>
    given Arena = arena
    withScope { scope =>
      val smoke = new Smoke(night, LightGlsl.airLight)
      smoke.settings = settings
      val environments = scope(new EnvironmentStack(smoke))
      environments.open(glsl)
      val scene = scope(new Scene(glsl, smoke, HdrPicture.formats(), new LodByError(pixels = 1), lighting = LampLighting))
      scene.add(scene.load(Model(SolidMesh.box("floor", Pga3dAABB(Pga3dPoint(-50, -1, -50), Pga3dPoint(50, 0, 50))), Material("black", baseColor = LinearColor.black, roughness = 1))), Placement(Pga3dMotor.id))
      // so high that by both settings the finest cells are over the lamp
      val sources = for (up <- ArraySeq(0.6, 2.0, 3.4, 4.8); k <- 0 until 16) yield (at = Pga3dPoint(0, up, k - 7.5), smoke = smoke.source(SmokeKind.tyre.copy(radius = 1.6, spread = 0, turbulence = 0, rise = 0, billows = 0, life = 1000)))
      for (i <- 0 to 160) {
        for (source <- sources) source.smoke.emit(source.at + Pga3dVector(0.1 * i - 8, 0, 0), Pga3dVector.zero, amount = 0.5)
        smoke.advance(1.0 / 60)
      }

      val pose = Placement.at(at.x, at.y, at.z, yaw = turn)
      val lamps = new FrameLamps
      lamps.still.put(0, headlamp, pose.pose)
      val beam = scope(new BeamPictures)(headlamp.beam)
      val (width, high) = (400, 400)
      val picture = scope(new HdrPicture("test", width, high))
      val fovY = 2 * Math.atan(6 / (metres - at.y))
      val camera = Camera(Placement.looking(Pga3dPoint(at.x, metres, at.z - 1e-3), at).pose, fovY, aspect = 1)
      val viewpoint = Viewpoint(camera, picture)
      device.queue.run("test/smoke") { list =>
        val seen = scene.select(list, viewpoint)
        lamps.write(list, viewpoint, count = 1)(_ => LampRow.of(headlamp, beam, pose, SeenArea.none))
        environments.drawLit(list, lamps.address)
        scene.opaque(list, scene.prepass(list, seen, picture), lamps)
        picture.resolve(list)
      }
      val pixels = HdrTestPixels.of(picture)
      (ahead, aside) => {
        val place = at + pose.pose.axisZ * ahead + pose.pose.axisX * aside
        val way = place - viewpoint.position
        val (x, y) = (way.antiDotI(camera.axisRight), way.antiDotI(camera.axisUp))
        val scale = high / 2 / 6.0
        pixels.nits((width / 2 + x * scale).toInt, (high / 2 - y * scale).toInt).g
      }
    }
  }

  private val step = 0.15
  private val area = for (i <- -16 to 5; k <- -10 to 10) yield (ahead = step * i, aside = step * k)

  /** by the light behind the lamp, off by so many metres, of the most there is, and by how far the picture of one place of the lamp is from the mean of all */
  for ((name, settings, metres, behind, mostBehind, mostOff) <- ArraySeq(
    ("the usual settings", SmokeSettings(), 10.0, 0.5, 0.05, 0.35), ("the usual settings", SmokeSettings(), 15.0, 0.5, 0.05, 0.35), ("the usual settings", SmokeSettings(), 25.0, 0.5, 0.05, 0.35),
    ("those of a weak card", SmokeSettings.light, 10.0, 0.5, 0.05, 0.35), ("those of a weak card", SmokeSettings.light, 15.0, 1.0, 0.05, 0.35), ("those of a weak card", SmokeSettings.light, 25.0, 1.5, 0.1, 0.6))) {
    deviceTest(s"from $metres m above a headlamp in smoke looks the same wherever it stands and however it is turned, and is dark behind, by $name") {
      val pictures = for (((x, z), i) <- ArraySeq((0.1, 0.2), (-0.4, 0.6), (0.5, -0.3), (0.75, 0.75), (0.3, -0.7), (-0.8, 0.0)).zipWithIndex) yield {
        val seen = seenFrom(metres, settings, Pga3dPoint(x, 0.65, z), turn = 0.4 * i)
        area.map(place => (for (a <- -1 to 1; b <- -1 to 1) yield seen(place.ahead + a * step / 3, place.aside + b * step / 3)).sum / 9)
      }
      val mean = area.indices.map(k => pictures.map(_(k)).sum / pictures.size)
      val off = pictures.map(lit => Math.sqrt(area.indices.map(k => Math.pow(lit(k) - mean(k), 2)).sum / mean.map(x => x * x).sum))
      val dark = pictures.map(lit => area.indices.filter(k => area(k).ahead <= -behind).map(lit(_)).max / lit.max)
      info(s"off the mean by ${off.map(x => f"$x%.2f").mkString(" ")}, behind by $behind m ${dark.map(x => f"$x%.3f").mkString(" ")}")
      assert(off.max < mostOff && dark.max < mostBehind)
    }
  }
}

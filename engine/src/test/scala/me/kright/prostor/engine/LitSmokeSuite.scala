package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.light.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.{LodByError, Scene, SceneNode, ShadowCuller, ShadowImage}
import me.kright.prostor.smoke.{Smoke, SmokeKind}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Smoke in the light and the shadows of `prostor-light`: a bank of it 10 m before an eye that looks along z, x to the left, over a black floor. */
class LitSmokeSuite extends GlslDeviceSuite {
  private val (width, height) = (240, 80)
  private val eye = Pga3dPoint(0, 1.5, 0)
  private val black = Material("black", baseColor = LinearColor.black, roughness = 1)
  private val night = new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))

  private final class Stage(below: Environment, lamp: Lamp, at: Pga3dPoint)(using device: VulkanDevice, arena: Arena) extends AutoCloseable {
    private val scope = new CloseableScope
    val smoke: Smoke = new Smoke(below, LightGlsl.airLight)
    private val environments = scope(new EnvironmentStack(smoke))
    environments.open(glsl)
    private val scene = scope(new Scene(glsl, smoke, HdrPicture.formats(), new LodByError(pixels = 1), lighting = LampLighting))
    scene.prepare(ShadowImage.formats)
    private val picture = scope(new HdrPicture("test", width, height))
    private val viewpoint = Viewpoint(Camera(Pga3dTranslator.addVector(eye - Pga3dPoint(0, 0, 0)).toMotor, fovY = 0.4, aspect = width.toDouble / height), picture)
    private val culler = scope(new ShadowCuller(glsl))
    private val sun = scope(new SunMaps(scene))
    private val maps = scope(new LampMaps(scene, scope(new MapRowPlacer(glsl)), LampShadows(texelsAFrame = Int.MaxValue)))
    private val pose = Placement(Pga3dTranslator.addVector(at - Pga3dPoint(0, 0, 0)).toMotor)
    private val beam = scope(new BeamPictures)(lamp.beam)
    private val lamps = new FrameLamps
    lamps.still.put(0, lamp, pose.pose)
    add(Pga3dAABB(Pga3dPoint(-50, -1, -50), Pga3dPoint(50, 0, 50)))

    // four sweeps from side to side, and no wind
    private val sources = ArraySeq.fill(4)(smoke.source(SmokeKind.tyre.copy(rise = 0, billows = 0, life = 1000)))
    for (i <- 0 to 40) {
      for ((source, k) <- sources.zipWithIndex) source.emit(Pga3dPoint(0.2 * i - 4, 0.4 + 0.6 * k, 10), Pga3dVector.zero, amount = 3)
      smoke.advance(0.05)
    }

    def add(box: Pga3dAABB): SceneNode = scene.add(scene.load(Model(SolidMesh.box("box", box), black)), Placement(Pga3dMotor.id))

    def move(node: SceneNode, x: Double): Unit = scene.move(node, Pga3dTranslator.addVector(Pga3dVector(x, 0, 0)).toMotor)

    /** the light from the bank at an x and a height of the world, cd/m² */
    def drawn(hasShadows: Boolean = true, up: Double = eye.y): Double => Double = {
      device.queue.run("test/smoke") { list =>
        val seen = scene.select(list, viewpoint)
        if (hasShadows) {
          val draws = culler.begin(list, seen)
          sun.plan(list, seen, draws)
          maps.plan(list, seen, lamps, draws)
          culler.cull(list, draws)
          sun.draw(list)
          maps.draw(list)
          sun.write(list, seen)
          maps.write(list, seen)
        }
        lamps.write(list, viewpoint, count = 1, sun = if (hasShadows) sun else null, maps = if (hasShadows) maps else null)(_ => LampRow.of(lamp, beam, pose, SeenArea.none))
        environments.drawLit(list, lamps.address)
        scene.opaque(list, scene.prepass(list, seen, picture), lamps)
        picture.resolve(list)
      }
      val pixels = HdrTestPixels.of(picture)
      val metre = height / (2 * 10 * Math.tan(0.2))
      x => pixels.nits((width / 2 - x * metre).toInt, (height / 2 - (up - eye.y) * metre).toInt).g
    }

    override def close(): Unit = scope.close()
  }

  private def staged(below: Environment, lamp: Lamp, at: Pga3dPoint)(body: Stage => Unit)(using VulkanDevice): Unit = {
    Using.resource(Arena.ofShared())(arena => Using.resource(new Stage(below, lamp, at)(using summon, arena))(body))
  }

  private val left = ArraySeq(0.8, 1.2, 1.6, 2.0)
  private val right = left.map(-_)

  deviceTest("a wall between a lamp and smoke darkens what is behind it") {
    staged(night, Lamp(Beam.point(1000), LampColor.white, reach = 40), at = Pga3dPoint(-6, 1.5, 10)) { stage =>
      val before = stage.drawn()
      stage.add(Pga3dAABB(Pga3dPoint(0, 0, 8), Pga3dPoint(0.1, 8, 12)))
      val (after, without) = (stage.drawn(), stage.drawn(hasShadows = false))
      info(s"${(left ++ right).map(x => f"${after(x) / before(x)}%.3f").mkString(" ")}")
      for (x <- left) assert(before(x) > 0.1 && after(x) < 0.03 * before(x) && Math.abs(without(x) / before(x) - 1) < 0.02, x)
      for (x <- right) assert(Math.abs(after(x) / before(x) - 1) < 0.05, x)
    }
  }

  deviceTest("by day a roof darkens the smoke under it; without one smoke is as bright with maps as without, close to the ground too") {
    val sunlit = new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(Pga3dVector(0.3, 1, -0.2).normalizedByNorm, Illuminance(80_000, 80_000, 80_000)))
    staged(sunlit, Lamp(Beam.point(1), LampColor.white, reach = 1), at = Pga3dPoint(0, 30, 0)) { stage =>
      for (up <- ArraySeq(0.15, 0.4, eye.y)) {
        val (without, before) = (stage.drawn(hasShadows = false, up), stage.drawn(up = up))
        info(s"${(left ++ right).map(x => f"${before(x) / without(x)}%.3f").mkString(" ")}")
        for (x <- left ++ right) assert(without(x) > 0 && Math.abs(before(x) / without(x) - 1) < 0.02, s"$x $up")
      }
      val before = stage.drawn()
      stage.add(Pga3dAABB(Pga3dPoint(0, 5, 5), Pga3dPoint(8, 5.2, 15)))
      val after = stage.drawn()
      info(s"${(left ++ right).map(x => f"${after(x) / before(x)}%.3f").mkString(" ")}")
      // it is thrown 1.4 m to the right
      for (x <- left) assert(after(x) < 0.05 * before(x), x)
      for (x <- right.drop(2)) assert(after(x) > 0.9 * before(x), x)
    }
  }

  deviceTest("the shadow of a post that goes by goes through smoke without a jump") {
    staged(night, Lamp(Beam.point(1000), LampColor.white, reach = 40), at = Pga3dPoint(0, 1.5, 15)) { stage =>
      val clear = stage.drawn()
      val post = stage.add(Pga3dAABB(Pga3dPoint(-0.15, 0, 12), Pga3dPoint(0.15, 3, 12.3)))
      val places = ArraySeq.tabulate(21)(i => 0.15 * (i - 10))
      val frames = for (frame <- 0 until 60) yield {
        stage.move(post, 0.02 * frame - 0.6)
        val seen = stage.drawn()
        places.map(x => seen(x) / clear(x))
      }
      val jumps = frames.lazyZip(frames.drop(1)).lazyZip(frames.drop(2)).map((a, b, c) => a.indices.map(i => Math.abs(a(i) - 2 * b(i) + c(i))).max)
      info(f"the darkest ${frames.flatten.min}%.2f, the largest second difference ${jumps.max}%.3f, the mean of the largest ${jumps.sum / jumps.size}%.3f")
      assert(frames.flatten.min < 0.7 && jumps.sum / jumps.size < 0.065)
    }
  }
}

package me.kright.prostor.engine

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{DirectionalLight, Environment, Illuminance, PlainEnvironment, Radiance}
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.model.*
import me.kright.prostor.raytracing.{RayMaterial, RaySettings}
import me.kright.prostor.scene.{MirrorMaterial, MirrorsByCamera, SceneView}
import me.kright.prostor.vulkan.*

import java.util.concurrent.{Executor, ForkJoinPool}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** a wall of chrome ahead and a red wall behind who looks at it, under a blue sky */
class AppRaysSuite extends ProstorAppTests {
  private val sky: Environment = new PlainEnvironment(Radiance(0, 0, 1000), Radiance(0, 0, 1000), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))
  private val chrome = Material("chrome", baseColor = LinearColor.white, metallic = 1, roughness = 0.05)

  private def withApp[T](card: VulkanPhysicalDevice, hasRays: Boolean = true, needs: VulkanNeeds = VulkanNeeds(), material: Material = RayMaterial(chrome), executor: Executor | Null = null)
                        (body: (ProstorApp, ArrayBuffer[String]) => T): T = {
    val told = ArrayBuffer[String]()
    Using.resource(new ProstorApp("test", 160, 100, new HeadlessRun(Int.MaxValue, loadsAtOnce = executor == null), environment = sky, validation = VulkanValidation.Core, card = sameAs(card),
      needs = needs, hasRays = hasRays, cache = null, executor = if (executor == null) ForkJoinPool.commonPool else executor, tell = told += _)) { app =>
      stand(app, "chrome", z = 4, material)
      stand(app, "wall", z = -6, Material("wall", baseColor = LinearColor.black, emission = LinearColor(3000, 0, 0)))
      body(app, told)
    }
  }

  private def stand(app: ProstorApp, name: String, z: Double, material: Material): Unit =
    app.build(name) {
      // counter-clockwise for who stands at 0
      val corners = ArraySeq((-9, -9), (-9, 9), (9, 9), (9, -9)).map((x, y) => Pga3dPoint(x * Math.signum(z), y, z))
      Model(Mesh(name, FlatArray.from(corners), Array(0, 1, 2, 0, 2, 3)), material)
    }

  private def draw(app: ProstorApp, frames: Int = 1): Radiance = {
    for (_ <- 0 until frames) emptyTurn(app)
    app.pixel(80, 50).radiance
  }

  private def isWall(seen: Radiance): Boolean = seen.r > 1000 && seen.b < 100

  private def isSky(seen: Radiance): Boolean = seen.r < 100 && seen.b > 500

  cardTest("an app with rays mirrors what is behind; the setting takes that away and brings it back in the next frame, and makes shaders for the first time only") { card =>
    withApp(card) { (app, told) =>
      if (!app.device.has(VulkanFeature.RayQuery)) cancel(s"$card has no ray queries")
      assert(isWall(draw(app, frames = 8)) && app.limits.hasRays && told.isEmpty)
      val rays = app.rays.nn
      assert(rays.things == 2 && rays.pending == 0)

      def made: (Seq[Int], Long) = (app.device.lifetimes.live.collect { case program: VulkanProgram => program.pipelines.size }, rays.bytes)
      val withRays = made
      app.settings = app.settings.copy(rays = RaySettings(perPixel = 0))
      assert(isSky(draw(app)))
      val before = made
      assert(before(0).sum > withRays(0).sum && before(1) == withRays(1))
      def ask(settings: RaySettings): Radiance = {
        app.settings = app.settings.copy(rays = settings)
        val seen = draw(app)
        assert(!app.isChanging && made == before)
        seen
      }
      assert(isWall(ask(RaySettings(perPixel = 2, hasGlass = false))))
      assert(isSky(ask(RaySettings(perPixel = 0))))
      assert(isSky(ask(RaySettings(metres = 1))))
    }
  }

  cardTest("a setting that needs other shaders waits for them beside the frames, which mirror as before till then, and the last asked for wins") { card =>
    val executor = new HeldExecutor
    withApp(card, executor = executor) { (app, _) =>
      if (!app.device.has(VulkanFeature.RayQuery)) cancel(s"$card has no ray queries")
      def isMirrored: Boolean = isWall(draw(app))
      executor.runAll()
      for (_ <- 0 until 20 if !isMirrored) executor.runAll()
      val withRays = app.settings
      val without = withRays.copy(rays = RaySettings(perPixel = 0))
      app.settings = without
      for (_ <- 0 until 3) assert(isMirrored && app.isChanging && app.settings == without)
      app.settings = withRays
      assert(isMirrored)
      executor.runAll()
      assert(isMirrored && isMirrored && !app.isChanging)

      app.settings = without
      executor.runAll()
      assert(isSky(draw(app, frames = 2)) && !app.isChanging)
      app.settings = withRays
      assert(isMirrored && !app.isChanging)
    }
  }

  cardTest("a model that comes while rays run is loaded once rays can meet it, and till then a placeholder stands for it; without rays it is there at once") { card =>
    def framesAfterReading(perPixel: Int): Int = {
      val executor = new HeldExecutor
      withApp(card, executor = executor) { (app, _) =>
        if (!app.device.has(VulkanFeature.RayQuery)) cancel(s"$card has no ray queries")
        executor.runAll()
        for (_ <- 0 until 20) { draw(app); executor.runAll() }
        app.settings = app.settings.copy(rays = RaySettings(perPixel = perPixel))
        for (_ <- 0 until 20) { draw(app); executor.runAll() }
        assert(isWall(draw(app)) == (perPixel > 0) && !app.isChanging)
        // before the wall that is behind who looks
        val green = app.build("green") {
          val corners = ArraySeq((-8, -8), (-8, 8), (8, 8), (8, -8)).map((x, y) => Pga3dPoint(-x, y, -5))
          Model(Mesh("green", FlatArray.from(corners), Array(0, 1, 2, 0, 2, 3)), Material("green", baseColor = LinearColor.black, emission = LinearColor(0, 3000, 0)))
        }
        executor.runAll()
        var frames = 0
        while (!green.isLoaded && frames < 30) {
          val seen = draw(app)
          if (!green.isLoaded) {
            assert(green.root.isAwaited && green.node("green") == null && seen.g < 1000)
            frames += 1
          }
          else assert((seen.g > 1000) == (perPixel > 0), "in the very frame")
        }
        assert(green.isLoaded && !green.root.isAwaited && green.root.children.size == 1)
        frames
      }
    }

    assert(framesAfterReading(perPixel = 0) == 0)
    val withRays = framesAfterReading(perPixel = 1)
    assert(withRays >= 2 && withRays <= 6)
  }

  cardTest("rays are counted and their light is shown alone in place of the light, none where they are switched off; without `hasRays` that is refused") { card =>
    withApp(card) { (app, _) =>
      if (!app.device.has(VulkanFeature.RayQuery)) cancel(s"$card has no ray queries")
      draw(app, frames = 8)
      def shown(view: SceneView): Seq[Int] = {
        app.view = view
        emptyTurn(app)
        shownBy(app).rgba(80, 50).take(3)
      }
      val one = SceneView.Rays.stops(1)
      assert(shown(SceneView.Rays) == Seq(one.red, one.green, one.blue).map(share => Math.round(255 * share).toInt))
      val light = shown(SceneView.RayLight)
      assert(light(0) > 50 && light(1) < 5 && light(2) < 5, light)
      app.settings = app.settings.copy(rays = RaySettings(perPixel = 0))
      assert(shown(SceneView.Rays) == Seq(0, 0, 0) && shown(SceneView.RayLight) == Seq(0, 0, 0))
    }
    withApp(card, hasRays = false) { (app, _) =>
      val message = intercept[IllegalArgumentException](app.view = SceneView.Rays).getMessage.nn
      assert(message.contains("`hasRays = true`"), message)
    }
  }

  test("rays are left on for a discrete card, and off for another until the player asks") {
    Using.resource(new VulkanInstance("rays", VulkanValidation.Off)) { instance =>
      assume(instance.devices.nonEmpty)
      for (card <- instance.devices) {
        val settings = new AppLimits(card, hasRays = true).withRaysIfDiscrete(AppSettings(samples = 2, rays = RaySettings(turns = 1)))
        assert(settings == AppSettings(samples = 2, rays = RaySettings(perPixel = if (card.discrete) 1 else 0, turns = 1)))
      }
    }
  }

  cardTest("a mirror goes by rays or by a camera and shows the same") { card =>
    withApp(card, material = MirrorMaterial(chrome)) { (app, _) =>
      if (!app.device.has(VulkanFeature.RayQuery)) cancel(s"$card has no ray queries")
      assert(isWall(draw(app, frames = 8)) && app.scene.mirrors.views.isEmpty)
      app.scene.mirrors.choice = MirrorsByCamera
      assert(isWall(draw(app)) && app.scene.mirrors.views.size == 1)
    }
  }

  cardTest("where the card cannot an app says so and shows the sky; one that has not asked for rays has none") { card =>
    withApp(card, needs = VulkanNeeds(without = Set(VulkanFeature.RayQuery))) { (app, told) =>
      assert(isSky(draw(app, frames = 3)) && !app.limits.hasRays)
      assert(told.size == 1 && told(0).contains(VulkanFeature.RayQuery.vulkanName) && app.rays.nn.refusal != null, told)
    }
    withApp(card, hasRays = false) { (app, told) =>
      assert(isSky(draw(app, frames = 3)) && !app.limits.hasRays && app.rays == null && told.isEmpty)
    }
  }
}

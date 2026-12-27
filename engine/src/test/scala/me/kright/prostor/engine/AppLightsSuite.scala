package me.kright.prostor.engine

import me.kright.gametools.pga3d.*
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.view.{DirectionalLight, Environment, Illuminance, PlainEnvironment, Radiance}
import me.kright.prostor.glsl.GlslReplacement
import me.kright.prostor.light.{Beam, Lamp, LampColor, LampShadows, LightGlsl, LightSettings, ShadowFilter, SunShadows}
import me.kright.prostor.loading.{HeldExecutor, LoadedModel}
import me.kright.prostor.model.*
import me.kright.prostor.smoke.{Smoke, SmokeKind}
import me.kright.prostor.vulkan.{VulkanPhysicalDevice, VulkanValidation}

import java.lang.foreign.Arena
import java.util.concurrent.{Executor, ForkJoinPool}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** seen from above: a floor of 8 m by 5 m, over which a lantern hangs, and a plate that is to cast a shadow */
class AppLightsSuite extends ProstorAppTests {
  private def under(lux: Double): PlainEnvironment =
    new PlainEnvironment(Radiance(0.01, 0.01, 0.01), Radiance(0.01, 0.01, 0.01), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(lux, lux, lux)))
  private val white = Material("white", baseColor = LinearColor(0.8, 0.8, 0.8), roughness = 1)
  /** it shines down */
  private val lamp = Lamp(Beam.cone(1000, inner = 1, outer = 1.2), LampColor.white, reach = 30)

  private def withApp(card: VulkanPhysicalDevice, environment: Environment, start: AppSettings = AppSettings(), executor: Executor = ForkJoinPool.commonPool, inspector: Boolean = false,
                      shaders: ArraySeq[GlslReplacement] = ArraySeq.empty)
                     (body: (ProstorApp, ArrayBuffer[String]) => Unit): Unit = {
    val told = ArrayBuffer[String]()
    Using.resource(new ProstorApp("test", 160, 100, new HeadlessRun(Int.MaxValue, loadsAtOnce = false), environment = environment, validation = VulkanValidation.Core, card = sameAs(card), executor = executor, inspector = inspector,
      placeholder = null, cache = null, startWith = _ => start, shaders = shaders, tell = told += _)) { app =>
      app.build("floor")(Model(box("floor", Pga3dPoint(-50, -1, -50), Pga3dPoint(50, 0, 50)), white))
      body(app, told)
    }
  }

  private def box(name: String, low: Pga3dPoint, high: Pga3dPoint)(using Arena): Mesh = SolidMesh.box(name, Pga3dAABB(low, high))

  private def draw(app: ProstorApp, frames: Int = 1): Unit = {
    val camera = new FlyingCamera(Pga3dPoint(0, 12, 0))
    camera.lookAt(Pga3dPoint(0, 0, 0.01))
    for (_ <- 0 until frames) {
      assert(app.nextFrame())
      app.draw(app.look(camera.pose, fovY = 0.42))
    }
  }

  /** green, from the left, where +x is, to the right */
  private def nits(app: ProstorApp, x: Int): Double = app.pixel(x, 50).radiance.g

  private def shade(app: ProstorApp, x: Double, y: Double): LoadedModel =
    app.build("plate")(Model(box("plate", Pga3dPoint(x - 1, y, -1), Pga3dPoint(x + 1, y + 0.1, 1)), white))

  /** 5 m above the floor a node that looks down */
  private def lantern: Model = {
    val down = Pga3dTranslator.addVector(Pga3dVector(0, 5, 0)).geometric(Pga3dRotor.rotation(from = Pga3dVector(0, 0, 1), to = Pga3dVector(0, -1, 0)))
    new Model(Node("post", Placement.id, ArraySeq.empty, ArraySeq(Node("bulb", Placement(down), ArraySeq.empty, ArraySeq.empty))), ArraySeq.empty)
  }

  cardTest("the sun of an app casts shadows with no word said; the setting takes them away and their memory, and brings them back, between two frames") { card =>
    withApp(card, under(lux = 1000), executor = _.run()) { (app, told) =>
      // above the picture: only its shadow is seen
      shade(app, x = 2, y = 20)
      draw(app, frames = 5)
      val (inShadow, inLight) = (nits(app, 40), nits(app, 120))
      assert(inShadow < 0.02 * inLight && inLight > 200)
      assert(app.shadows.bytes >= (96L << 20) && app.shadows.lamps == null)
      app.settings = app.settings.copy(light = app.settings.light.copy(sun = null))
      draw(app, frames = 5)
      assert(app.shadows.bytes == 0 && nits(app, 40) == inLight && told.isEmpty)
      app.settings = app.settings.copy(light = LightSettings(sun = SunShadows(side = 1024)))
      draw(app, frames = 5)
      assert(app.shadows.bytes < (30L << 20) && nits(app, 40) == inShadow)
    }
  }

  private val withPenumbra = AppSettings(light = LightSettings(sun = SunShadows(filter = ShadowFilter.Penumbra)))

  /** of the whole line that the edge of a shadow goes across */
  private def line(app: ProstorApp): ArraySeq[Double] = ArraySeq.tabulate(160)(nits(app, _))

  private def widthOfEdges(app: ProstorApp): Int = {
    val seen = line(app)
    seen.count(one => one > 0.05 * seen.max && one < 0.95 * seen.max)
  }

  cardTest("the penumbra of the sun is compiled beside the frames, which go on with a tent; it stays with other texts of the program, and leaves when it is off") { card =>
    val executor = new HeldExecutor
    withApp(card, under(lux = 1000), executor = executor) { (app, told) =>
      shade(app, x = 2, y = 60)
      executor.runAll()
      draw(app, frames = 5)
      val tent = line(app)
      val width = widthOfEdges(app)
      val before = app.settings

      app.settings = withPenumbra
      for (_ <- 0 until 3) {
        draw(app)
        assert(app.isChangingShaders && line(app) == tent)
      }
      executor.runAll()
      draw(app)
      val penumbra = line(app)
      assert(!app.isChangingShaders && widthOfEdges(app) >= width + 6, s"$width and ${widthOfEdges(app)}")

      app.changeShaders(ArraySeq(new GlslReplacement("srgb", EngineGlsl("srgb").text)))
      draw(app)
      executor.runAll()
      draw(app)
      assert(line(app) == penumbra && app.glsl.replacements.map(_.name) == ArraySeq("srgb", "sun_filter"))

      app.settings = before
      draw(app)
      assert(line(app) == tent && app.isChangingShaders)
      executor.runAll()
      draw(app, frames = 3)
      assert(line(app) == tent && !app.isChangingShaders && app.glsl.replacements.map(_.name) == ArraySeq("srgb") && told.isEmpty)
    }
  }

  cardTest("an app that begins with the penumbra of the sun has it in its first shaders; a filter of the program's own stays in its place") { card =>
    withApp(card, under(lux = 1000), withPenumbra) { (app, _) =>
      assert(app.glsl.replacements.map(_.text) == ArraySeq(LightGlsl.penumbra.text))
      draw(app, frames = 2)
      assert(!app.isChangingShaders)
    }
    val none = new GlslReplacement("sun_filter", "float sunLit(ShadowSampling sampling, ShadowPlace place) { return 1.0; }")
    withApp(card, under(lux = 1000), withPenumbra, shaders = ArraySeq(none)) { (app, _) =>
      draw(app, frames = 2)
      assert(app.glsl.replacements.map(_.text) == ArraySeq(none.text) && !app.isChangingShaders)
    }
  }

  cardTest("a lamp shines from the node of a model that is still read, casts shadows, and is switched; by night without lamps nothing is made for light") { card =>
    val executor = new HeldExecutor
    withApp(card, under(lux = 0), executor = executor) { (app, told) =>
      executor.runAll()
      draw(app, frames = 3)
      assert(app.shadows.bytes == 0 && nits(app, 80) < 1)

      val post = app.build("post")(lantern)
      val bulb = app.lights.add(lamp, post.root, "bulb")
      app.lights.add(lamp, post.root, "lamp")
      draw(app, frames = 3)
      assert(!bulb.isThere && nits(app, 80) < 1 && told.isEmpty)
      executor.runAll()
      draw(app, frames = 3)
      assert(bulb.isThere && nits(app, 80) > 5 && told.size == 1 && told(0).contains("'lamp'") && told(0).contains("bulb"), told)

      shade(app, x = 0, y = 3)
      executor.runAll()
      draw(app, frames = 5)
      assert(nits(app, 40) < 1 && nits(app, 10) > 2)
      bulb.factor = 0
      draw(app)
      assert(nits(app, 80) < 1 && nits(app, 20) < 1)
    }
  }

  cardTest("the panels of F1 count the maps of shadows while they are open") { card =>
    withApp(card, under(lux = 1000), executor = _.run(), inspector = true) { (app, _) =>
      val plate = shade(app, x = 2, y = 5)
      def drive(frames: Int): Unit = for (i <- 0 until frames) {
        app.scene.move(plate.root, Placement.at(0, 0, 0.1 * i))
        draw(app)
      }

      drive(frames = 5)
      assert(app.lights.counts.isEmpty)
      app.inspecting.nn.showsPanels = true
      drive(frames = 10)
      assert(app.lights.counts.exists(_.triangles == 12))
      app.inspecting.nn.showsPanels = false
      drive(frames = 1)
      assert(!app.lights.isCounting)
    }
  }

  cardTest("smoke of a program glows in the light of its lamps") { card =>
    val glows = for (airLight <- ArraySeq(LightGlsl.airLight, null)) yield {
      val smoke = if (airLight == null) new Smoke(under(lux = 0)) else new Smoke(under(lux = 0), airLight)
      var glow = 0.0
      withApp(card, smoke, executor = _.run()) { (app, _) =>
        app.build("coal")(Model(box("coal", Pga3dPoint(-9, 0, -9), Pga3dPoint(9, 0.01, 9)), Material("coal", baseColor = LinearColor.black, roughness = 1)))
        app.lights.add(lamp, app.build("post")(lantern).root, "bulb")
        val source = smoke.source(SmokeKind.tyre)
        for (_ <- 0 until 60) {
          source.emit(Pga3dPoint(0, 0.5, 0), Pga3dVector(0, 0.6, 0), amount = 40)
          smoke.advance(1.0 / 60)
        }
        draw(app, frames = 3)
        val smoky = nits(app, 80)
        smoke.reset()
        draw(app, frames = 3)
        glow = smoky / nits(app, 80)
      }
      glow
    }
    info(glows.mkString(" "))
    assert(glows(0) > 3 && glows(1) < 1.1)
  }
}

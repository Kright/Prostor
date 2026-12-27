package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.view.*
import me.kright.prostor.glsl.GlslReplacement
import me.kright.prostor.loading.{HeldExecutor, LoopWorks, ModelLoader}
import me.kright.prostor.model.*
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

import java.time.Instant
import java.util.concurrent.{Executor, ForkJoinPool, RejectedExecutionException}
import scala.collection.immutable.ArraySeq
import scala.util.Using

final case class Paint(level: Float, pad: Pad[12] = Pad()) derives GpuStruct

/** texts of a program that change while its frames go on */
class AppShadersChangeSuite extends ProstorAppTests {
  private val box = (x = 80, y = 45)

  private def lit(red: Int, green: Int, blue: Int, file: String = "mods/lit.glsl"): GlslReplacement = new GlslReplacement("lit",
    s"struct Lit { vec3 nits; float behind; };\nLit lit(Surface s, SurfacePoint at) { return Lit(vec3($red.0, $green.0, $blue.0), 0.0); }", file)

  private def liveApp(card: VulkanPhysicalDevice, executor: Executor, shaders: ArraySeq[GlslReplacement] = ArraySeq.empty, loadsAtOnce: Boolean = false,
                      types: ArraySeq[MaterialType[?]] = ArraySeq.empty, environment: Environment = ClearNoon()): ProstorApp =
    new ProstorApp("test", 160, 90, new HeadlessRun(frames = Int.MaxValue, loadsAtOnce = loadsAtOnce), environment = environment, shaders = shaders, types = types,
      validation = VulkanValidation.Core, card = sameAs(card), executor = executor, cache = null)

  /** without the executor of the app */
  private def withBox(app: ProstorApp, slot: MaterialSlot | Null = null): Unit = {
    val loader = new ModelLoader(app.scene, app.scope(new LoopWorks(ForkJoinPool.commonPool, isAtOnce = true)), placeholder = null)(using app.device)
    loader.build("box", me.kright.gametools.flatarray.FlatArray.from(ArraySeq(Placement.id))) {
      Model(SolidMesh.box("box", Pga3dAABB(Pga3dPoint(-1, -1, 4), Pga3dPoint(1, 1, 6))), Material("paint", slot = slot))
    }
  }

  private def lightOf(app: ProstorApp): Seq[Int] = {
    val light = app.pixel(box.x, box.y).radiance
    Seq(light.r, light.g, light.b).map(nits => (nits / 100).round.toInt)
  }

  private def programsOf(app: ProstorApp): Seq[String] = app.device.lifetimes.live.collect { case program: VulkanProgram => program.label }

  private def turnsUntil(app: ProstorApp)(isDone: => Boolean): Unit = {
    val until = System.nanoTime() + 60_000_000_000L
    while (!isDone) {
      assert(System.nanoTime() < until, "a minute")
      emptyTurn(app)
    }
  }

  cardTest("frames go on as they were while others are compiled, then all of them are with the new text; and back") { card =>
    val executor = new HeldExecutor
    Using.resource(liveApp(card, executor, ArraySeq(lit(500, 0, 0)))) { app =>
      withBox(app)
      emptyTurn(app)
      assert(lightOf(app) == Seq(5, 0, 0) && !app.isChangingShaders)

      app.changeShaders(ArraySeq(lit(0, 700, 0)))
      for (_ <- 0 until 3) {
        emptyTurn(app)
        assert(lightOf(app) == Seq(5, 0, 0) && app.isChangingShaders)
      }
      executor.runAll()
      emptyTurn(app)
      assert(lightOf(app) == Seq(0, 7, 0) && !app.isChangingShaders && app.shadersFailure == null)
      assert(app.glsl.replacements.map(_.text) == ArraySeq(lit(0, 700, 0).text))

      app.changeShaders(ArraySeq.empty)
      emptyTurn(app)
      executor.runAll()
      emptyTurn(app)
      assert(lightOf(app).min > 10, "the light of noon")
      emptyTurn(app)
      assert(executor.held.isEmpty && !app.isChangingShaders)
    }
  }

  cardTest("while frames are in flight and a pool compiles, no frame is of both texts, and nothing is left on the device") { card =>
    Using.resource(liveApp(card, ForkJoinPool.commonPool, ArraySeq(lit(100, 0, 100)), environment = new EarthSky(TestPlace.moscow.at(Instant.parse("2026-06-21T12:00:00Z"))))) { app =>
      withBox(app)
      new AppEye(app)
      for (_ <- 0 until 4) emptyTurn(app)
      val programs = programsOf(app)
      for (i <- 1 to 4) {
        app.changeShaders(ArraySeq(lit(100 * i, 0, 100), new GlslReplacement("sky", EngineGlsl("sky").text + s"\nconst int change = $i;")))
        turnsUntil(app)(!app.isChangingShaders)
        assert(app.shadersFailure == null)
        assert(lightOf(app) == Seq(i, 0, 1))
      }
      app.device.queue.flush().await()(using app.device)
      assert(programsOf(app) == programs && app.device.lifetimes.waitingCount == 0)
    }
  }

  cardTest("a text that is wrong leaves the picture, and is told with its file and line until another is asked for") { card =>
    Using.resource(liveApp(card, ForkJoinPool.commonPool, ArraySeq(lit(500, 0, 0)))) { app =>
      withBox(app)
      emptyTurn(app)
      app.changeShaders(ArraySeq(new GlslReplacement("lit", "struct Lit { vec3 nits; float behind; };\nLit lit(Surface s, SurfacePoint at) { return nothing; }", "mods/lit.glsl")))
      turnsUntil(app)(!app.isChangingShaders)
      val message = app.shadersFailure.nn.getMessage.nn
      assert(message.contains("mods/lit.glsl:2: error: 'nothing' : undeclared identifier"))
      assert(app.report.endsWith(s"\nthe shaders are as before: $message"))
      emptyTurn(app)
      assert(lightOf(app) == Seq(5, 0, 0) && app.glsl.replacements.map(_.text) == ArraySeq(lit(500, 0, 0).text))

      app.changeShaders(ArraySeq(lit(0, 0, 900)))
      assert(app.shadersFailure == null)
      turnsUntil(app)(!app.isChangingShaders)
      assert(lightOf(app) == Seq(0, 0, 9))
    }
  }

  cardTest("the last of several is drawn, whichever was being compiled; an unknown name and two for one are refused where they are asked for") { card =>
    val executor = new HeldExecutor
    Using.resource(liveApp(card, executor, ArraySeq(lit(500, 0, 0)))) { app =>
      withBox(app)
      app.changeShaders(ArraySeq(lit(0, 700, 0)))
      emptyTurn(app)
      app.changeShaders(ArraySeq(lit(0, 0, 900)))
      executor.runAll()
      emptyTurn(app)
      assert(lightOf(app) == Seq(5, 0, 0) && app.isChangingShaders)
      executor.runAll()
      emptyTurn(app)
      assert(lightOf(app) == Seq(0, 0, 9) && !app.isChangingShaders)

      val unknown = intercept[IllegalArgumentException](app.changeShaders(ArraySeq(new GlslReplacement("litt", "", "mods/litt.glsl"))))
      assert(unknown.getMessage.nn.startsWith("test: mods/litt.glsl for `litt`, and no shader has such a piece; there are "))
      val twice = intercept[IllegalArgumentException](app.changeShaders(ArraySeq(lit(1, 1, 1, "a.glsl"), lit(2, 2, 2, "b.glsl"))))
      assert(twice.getMessage.nn == "`lit` is replaced by a.glsl and by b.glsl: only one can stand in its place")
      emptyTurn(app)
      assert(lightOf(app) == Seq(0, 0, 9) && !app.isChangingShaders)
    }
  }

  cardTest("shaders made while others were compiled come after, and then nothing is looked for") { card =>
    val executor = new HeldExecutor
    Using.resource(liveApp(card, executor, ArraySeq(new GlslReplacement("srgb", EngineGlsl("srgb").text)))) { app =>
      emptyTurn(app)
      app.changeShaders(ArraySeq(lit(0, 700, 0)))
      emptyTurn(app)
      executor.runAll()
      withBox(app)
      emptyTurn(app)
      assert(lightOf(app).min > 10, "the scene was made with the texts before")
      emptyTurn(app)
      assert(app.isChangingShaders)
      executor.runAll()
      emptyTurn(app)
      assert(lightOf(app) == Seq(0, 7, 0))
      for (_ <- 0 until 3) emptyTurn(app)
      assert(!app.isChangingShaders && executor.held.isEmpty)
    }
  }

  cardTest("a run without a window changes at the next frame; an executor that takes no work is told; an app closed meanwhile leaves nothing") { card =>
    Using.resource(liveApp(card, _ => throw new AssertionError("the executor"), loadsAtOnce = true)) { app =>
      withBox(app)
      emptyTurn(app)
      app.changeShaders(ArraySeq(lit(0, 700, 0)))
      emptyTurn(app)
      assert(lightOf(app) == Seq(0, 7, 0))
    }
    Using.resource(liveApp(card, _ => throw new RejectedExecutionException("full"))) { app =>
      emptyTurn(app)
      app.changeShaders(ArraySeq(lit(0, 700, 0)))
      emptyTurn(app)
      assert(!app.isChangingShaders && app.shadersFailure.nn.getMessage == "full")
    }
    val executor = new HeldExecutor
    Using.resource(liveApp(card, executor)) { app =>
      withBox(app)
      emptyTurn(app)
      app.changeShaders(ArraySeq(lit(0, 700, 0)))
      emptyTurn(app)
      executor.runAll()
    }
  }

  cardTest("a pass of the program and a material of its own follow, by their own names") { card =>
    val painted = MaterialType[Paint]("painted", "Surface surface(SurfacePoint at, MaterialRow row, Paint own) {\n  Surface s = standardSurface(at, row);\n  s.color = vec3(1.0);\n  return s;\n}")(
      (_, _) => Paint(1))
    Using.resource(liveApp(card, ForkJoinPool.commonPool, ArraySeq(lit(500, 0, 0)), types = ArraySeq(painted))) { app =>
      withBox(app, MaterialSlot("painted", Map.empty, Map.empty))
      Using.resource(new TestDots(app.glsl)(using app.device)) { dots =>
        def turn(): Unit = {
          assert(app.nextFrame())
          val viewpoint = app.look(Pga3dMotor.id)
          app.draw(viewpoint)(dots.draw(_, app.picture, app.picture.kept, viewpoint, ArraySeq(Dot(Pga3dPoint(0, 0, 3), radius = 6, Radiance(1, 1, 1)))))
        }

        turn()
        assert(lightOf(app) == Seq(0, 0, 0))
        val lamp = new GlslReplacement("dots.frag", "layout(location = 0) out vec4 color;\nvoid main() { color = vec4(toFrame(vec3(0.0, 0.0, 800.0), push.views.at[0].scale), 1.0); }")
        val own = new GlslReplacement("painted", "Surface surface(SurfacePoint at, MaterialRow row, Paint own) { return standardSurface(at, row); }")
        app.changeShaders(ArraySeq(lamp, own))
        val until = System.nanoTime() + 60_000_000_000L
        while (app.isChangingShaders && System.nanoTime() < until) turn()
        assert(app.shadersFailure == null && lightOf(app) == Seq(0, 0, 8))
      }
    }
  }
}

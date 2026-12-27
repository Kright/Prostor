package me.kright.prostor.engine

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.loading.{HeldExecutor, LoadedModel}
import me.kright.prostor.model.*
import me.kright.prostor.raytracing.{RayMaterial, RaySettings}
import me.kright.prostor.scene.{ShaderCompiling, ShaderHalt}
import me.kright.prostor.vulkan.*

import java.util.concurrent.{Executor, ForkJoinPool}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** when an app makes the shaders of its scene: `compiling`, `prepare` */
class AppCompilingSuite extends ProstorAppTests {
  private val paint = Material("paint", baseColor = LinearColor(0.8, 0.1, 0.1))
  private val glass = paint.copy(state = MaterialState.Blended, opacity = 0.3)

  private def withPaint[T](card: VulkanPhysicalDevice, compiling: ShaderCompiling, executor: Executor | Null = null, hasRays: Boolean = false, material: Material = paint)
                          (body: (ProstorApp, LoadedModel) => T): T =
    Using.resource(new ProstorApp("test", 64, 64, new HeadlessRun(Int.MaxValue, loadsAtOnce = executor == null), validation = VulkanValidation.Core, card = sameAs(card), cache = null,
      hasRays = hasRays, compiling = compiling, executor = if (executor == null) ForkJoinPool.commonPool else executor)) { app =>
      val ball = app.build("ball", FlatArray.from(ArraySeq(Placement.at(0, 0, 4))))(Model(SolidMesh.sphere("ball", radius = 1), material))
      body(app, ball)
    }

  private def paintedAnew(app: ProstorApp, ball: LoadedModel, to: Material): Seq[Int] = {
    emptyTurn(app)
    val painted = ball.model.nn.materials(0)
    app.scene.change(painted, to)
    emptyTurn(app)
    shownBy(app).rgba(32, 32)
  }

  cardTest("glass that no model had halts a frame of an app that makes shaders when needed, with its cause, and none of one that makes them beforehand; both show the same") { card =>
    val needed = withPaint(card, ShaderCompiling.WhenNeeded) { (app, ball) =>
      val seen = paintedAnew(app, ball, glass)
      val halt = app.scene.shaderHalt.nn
      assert(halt.cause.contains("'paint'") && halt.count > 0)
      seen
    }
    val beforehand = withPaint(card, ShaderCompiling.Beforehand) { (app, ball) =>
      val seen = paintedAnew(app, ball, glass)
      assert(app.scene.shaderHalt == null)
      seen
    }
    assert(needed == beforehand)
  }

  cardTest("what an app has prepared for other settings makes the change to them one without waiting") { card =>
    val executor = new HeldExecutor
    withPaint(card, ShaderCompiling.WhenNeeded, executor, hasRays = true, RayMaterial(paint)) { (app, ball) =>
      if (!app.device.has(VulkanFeature.RayQuery)) cancel(s"$card has no ray queries")
      for (_ <- 0 until 20 if !ball.isLoaded) {
        executor.runAll()
        emptyTurn(app)
      }
      val sky = app.settings.copy(rays = RaySettings(perPixel = 0))
      app.prepare(sky)
      executor.runAll()
      emptyTurn(app)

      app.settings = sky
      emptyTurn(app)
      assert(!app.isChanging && app.drawnSettings == sky && app.scene.shaderHalt == null)
    }
  }

  cardTest("settings that the card cannot do are refused by `prepare` as they are where they are asked for") { card =>
    withPaint(card, ShaderCompiling.WhenNeeded) { (app, _) =>
      assertThrows[IllegalArgumentException](app.prepare(app.settings.copy(samples = 3)))
    }
  }

  test("a halt that is seen is told once, a short one never") {
    val told = ArrayBuffer[String]()
    val watch = new ShaderWatch("Drive", told += _)
    val long = ShaderHalt("`Scene.change` of material 'paint'", count = 2, seconds = 1.5)
    for (last <- Seq(null, ShaderHalt("a list", count = 1, seconds = 0.001), long, long)) watch.update(last)
    assert(told.size == 1 && told(0).startsWith("Drive: the loop waited 1") && told(0).contains(long.cause) && told(0).contains("2 programs"))
    watch.update(ShaderHalt("a list", count = 1, seconds = 0.2))
    assert(told.size == 2)
  }
}

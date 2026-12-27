package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.view.*
import me.kright.prostor.glsl.GlslReplacement
import me.kright.prostor.loading.{HeldExecutor, LoopWorks, ModelLoader}
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.*

import java.util.concurrent.{Executor, ForkJoinPool}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** settings and shaders that change together */
class AppChangesSuite extends ProstorAppTests {
  private val light = AppSettings(samples = 1, color = VulkanFormat.B10G11R11Float)
  private val green = lit(0, 700)

  private def lit(red: Int, green: Int): ArraySeq[GlslReplacement] = ArraySeq(new GlslReplacement("lit",
    s"struct Lit { vec3 nits; float behind; };\nLit lit(Surface s, SurfacePoint at) { return Lit(vec3($red.0, $green.0, 100.0 * at.normal.y), 0.0); }"))

  private def appWith(card: VulkanPhysicalDevice, executor: Executor, start: AppSettings, shaders: ArraySeq[GlslReplacement], isAtOnce: Boolean = false): ProstorApp = {
    val app = new ProstorApp("test", 160, 90, new HeadlessRun(Int.MaxValue, loadsAtOnce = isAtOnce), startWith = _ => start, shaders = shaders,
      validation = VulkanValidation.Core, executor = executor, card = sameAs(card), cache = null)
    // without the executor of the app
    val loader = new ModelLoader(app.scene, app.scope(new LoopWorks(ForkJoinPool.commonPool, isAtOnce = true)), placeholder = null)(using app.device)
    loader.build("box", me.kright.gametools.flatarray.FlatArray.from(ArraySeq(Placement.id))) {
      Model(SolidMesh.box("box", Pga3dAABB(Pga3dPoint(-1, -1.3, 4), Pga3dPoint(1.2, 1, 6))), Material("paint"))
    }
    settled(app, executor)
  }

  private def drawn(app: ProstorApp): Seq[Byte] = HdrTestPixels.of(app.picture)(using app.device).stored.toSeq ++ shownBy(app).bytes

  private def begunWith(card: VulkanPhysicalDevice, settings: AppSettings, shaders: ArraySeq[GlslReplacement]): Seq[Byte] =
    Using.resource(appWith(card, ForkJoinPool.commonPool, settings, shaders, isAtOnce = true)) { app =>
      emptyTurn(app)
      drawn(app)
    }

  for (isShadersFirst <- Seq(true, false)) cardTest(
    s"${if (isShadersFirst) "settings are asked for while shaders are" else "shaders are asked for while settings are"} made: one after the other, and nothing is compiled in a frame") { card =>
    val executor = new HeldExecutor
    Using.resource(appWith(card, executor, AppSettings(), lit(500, 0))) { app =>
      def askShaders(): Unit = app.changeShaders(green)
      def askSettings(): Unit = app.settings = light

      emptyTurn(app)
      val before = drawn(app)
      if (isShadersFirst) askShaders() else askSettings()
      emptyTurn(app)
      if (isShadersFirst) askSettings() else askShaders()
      emptyTurn(app)
      assert(executor.held.size == 1 && app.isChanging && app.isChangingShaders && drawn(app) == before)

      executor.runAll()
      emptyTurn(app)
      assert(app.isChanging == isShadersFirst && app.isChangingShaders != isShadersFirst)
      assert(drawn(app) == (if (isShadersFirst) begunWith(card, AppSettings(), green) else begunWith(card, light, lit(500, 0))))

      emptyTurn(app)
      assert(executor.held.size == 1)
      executor.runAll()
      emptyTurn(app)
      assert(!app.isChanging && !app.isChangingShaders && app.shadersFailure == null && app.settingsFailure == null)
      assert(drawn(app) == begunWith(card, light, green))
    }
  }

  cardTest("both change again and again while frames go on: each picture is that of a run that began so, and nothing is left on the device") { card =>
    val kinds = for (settings <- Seq(AppSettings(), light); shaders <- Seq(lit(500, 0), green)) yield (settings, shaders)
    val begun = kinds.map((settings, shaders) => begunWith(card, settings, shaders))
    Using.resource(appWith(card, ForkJoinPool.commonPool, AppSettings(), lit(500, 0))) { app =>
      def programs: Int = app.device.lifetimes.live.count(_.isInstanceOf[VulkanProgram])

      emptyTurn(app)
      val atFirst = programs
      for (_ <- 0 until 3; (kind, expected) <- kinds.zip(begun).reverse) {
        app.settings = kind._1
        app.changeShaders(kind._2)
        val end = System.nanoTime() + 60_000_000_000L
        while (app.isChanging || app.isChangingShaders) {
          assert(System.nanoTime() < end)
          emptyTurn(app)
        }
        assert(app.shadersFailure == null && app.settingsFailure == null && drawn(app) == expected, kind._1)
      }
      assert(programs == atFirst)
    }
  }

  cardTest("a text that is wrong is given up, and the settings asked for with it are taken") { card =>
    Using.resource(appWith(card, ForkJoinPool.commonPool, AppSettings(), green, isAtOnce = true)) { app =>
      app.settings = light
      app.changeShaders(ArraySeq(new GlslReplacement("lit", "nonsense")))
      emptyTurn(app)
      assert(app.shadersFailure != null && app.settingsFailure == null && drawn(app) == begunWith(card, light, green))
    }
  }
}

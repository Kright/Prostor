package me.kright.prostor.engine

import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.engine.panel.LoadingPanel
import me.kright.prostor.view.{Displays, Dot, Radiance, TestDots}
import me.kright.prostor.glfw.{GlfwTestInput, GlfwWindow}
import me.kright.prostor.glsl.GlslReplacement
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.model.{Material, Model, Placement, SolidMesh}
import me.kright.prostor.raytracing.RayMaterial
import me.kright.prostor.sky.EarthSky
import org.lwjgl.glfw.GLFW.*

import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.{Executor, ForkJoinPool}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** the first second of a program with a window, and what the user does while it loads */
class AppStartSuite extends AppWindowTests {
  private def isOnDesktop(window: GlfwWindow): Boolean = glfwGetWindowAttrib(window.handle, GLFW_VISIBLE) == GLFW_TRUE

  private def sky: EarthSky = new EarthSky(TestPlace.moscow.at(TestPlace.summerDay))

  /** a monitor may be turned, as that of the Steam Deck is */
  private def isOfMonitor(app: ProstorApp): Boolean = {
    val monitor = app.window.nn.monitor
    Set(app.width, app.height) == Set(monitor.width, monitor.height)
  }

  /** @return whether the body was called */
  private def turn(app: ProstorApp): Boolean = {
    var isCalled = false
    assert(app.nextFrame())
    app.draw(app.look(Pga3dMotor.id))(_ => isCalled = true)
    isCalled
  }

  cardTest("a window is not on the desktop before its first picture, and then the loop turns while the shaders of the world are made") { card =>
    val executor = new HeldExecutor
    Using.resource(windowApp(card, executor = executor, environment = sky)) { app =>
      val window = app.window.nn
      app.scene
      assert(!isOnDesktop(window) && window.isHidden && app.nextFrame() && !isOnDesktop(window))
      app.draw(app.look(Pga3dMotor.id))(_ => fail("there is no sky yet"))
      assert(isOnDesktop(window) && !window.isHidden)
      for (_ <- 0 until 3) assert(!turn(app) && !app.isWorldReady && app.loading.name.nn == "the sky" && app.loading.total == 3)
      assert(shownBy(app).rgba(5, 5).take(3) == Seq(0, 0, 0))

      executor.runAll()
      assert(turn(app) && app.isWorldReady && !app.loading.isGoingOn)
      assert(app.pixel(48, 5).isBackground && app.pixel(48, 5).radiance.b > 100)
      val second = app.addWindow(80, 40).window.nn
      assert(!isOnDesktop(second))
      for (_ <- 0 until 20 if !isOnDesktop(second)) {
        assert(app.nextFrame())
        app.draw(app.look(Pga3dMotor.id, Displays.row(2, width = 1, height = 1, distance = 1)))
      }
      assert(isOnDesktop(second))
    }
  }

  cardTest("a scene that a program asks for first when it has drawn already is there at once, and the picture never goes dark") { card =>
    Using.resource(windowApp(card, executor = new HeldExecutor)) { app =>
      import app.given
      val pass = app.scope(new TestDots(app.glsl))
      for (i <- 0 until 4) {
        if (i == 2) app.scene
        assert(app.nextFrame())
        val viewpoint = app.look(Pga3dMotor.id)
        assert(app.isWorldReady)
        app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, ArraySeq(Dot(ProstorAppTests.straightAhead, radius = 9, Radiance(1e4, 0, 0)))))
        assert(app.pixel(app.width / 2, app.height / 2).radiance.r > 5e3, s"turn $i, ${app.width}x${app.height}")
      }
    }
  }

  cardTest("a shader of the program that is wrong is thrown by a nextFrame, with its file, and the app closes whole") { card =>
    val wrong = new GlslReplacement("lit", "none", "mods/lit.glsl")
    Using.resource(windowApp(card, shaders = ArraySeq(wrong))) { app =>
      app.scene
      val why = intercept[IllegalArgumentException] {
        val until = System.nanoTime() + 60_000_000_000L
        while (System.nanoTime() < until) turn(app)
      }
      assert(why.getMessage.nn.contains("mods/lit.glsl:1: error: "))
    }
  }

  cardTest("a start that is closed at each of its steps leaves nothing behind") { card =>
    for (turns <- 0 to 3) Using.resource(windowApp(card, environment = sky)) { app =>
      app.scene
      app.work("slow")(_ => Thread.sleep(60_000))
      for (_ <- 0 until turns) turn(app)
    }
  }

  cardTest("an app that is closed while threads help to compile ends cleanly, and one that comes to help afterwards finds nothing to do") { card =>
    val loop = Thread.currentThread
    for (milliseconds <- Seq(0, 3, 10, 30, 60, 100, 200)) {
      val late = new HeldExecutor
      val called = new AtomicInteger
      // every second helper comes when the app is gone
      val executor: Executor = work => if (!(Thread.currentThread eq loop) && called.getAndIncrement() % 2 == 1) late.execute(work) else ForkJoinPool.commonPool.execute(work)
      Using.resource(windowApp(card, executor = executor, environment = sky, hasRays = true)) { app =>
        app.scene
        app.build("car")(Model(SolidMesh.box("box", Pga3dAABB(Pga3dPoint(-1, -1, 5), Pga3dPoint(1, 1, 7))), RayMaterial(Material("paint"))))
        turn(app)
        Thread.sleep(milliseconds)
      }
      late.runAll()
    }
  }

  cardTest("the user clicks the cross, resizes, puts away, presses F11 and types while a program loads: each is answered by the next turn") { card =>
    val executor = new HeldExecutor
    Using.resource(windowApp(card, executor = executor, panels = true, inspector = true)) { app =>
      val window = app.window.nn
      val panel = new LoadingPanel(app)
      app.load(Path.of("no such file.glb")).onFailure(_ => ())
      app.work("a track")(_ => ())

      def loadingTurns(count: Int): Unit = for (_ <- 0 until count) {
        assert(app.nextFrame())
        panel.draw(isAlone = !app.isWorldReady)
        app.draw(app.look(Pga3dMotor.id))
      }

      def awaitThat(what: String)(isSo: => Boolean): Unit = {
        val until = System.nanoTime() + 10_000_000_000L
        while (!isSo) {
          assert(System.nanoTime() < until, s"$what; the window is ${window.width}x${window.height}, the picture ${app.width}x${app.height}, the monitor ${window.monitor.width}x${window.monitor.height}")
          loadingTurns(1)
        }
      }

      loadingTurns(3)
      glfwSetWindowSize(window.handle, 120, 80)
      awaitThat("the picture is of the new size")(app.width == 120 && app.height == 80)
      GlfwTestInput.alone(window) {
        GlfwTestInput.key(window, GLFW_KEY_W, GLFW_PRESS)
        loadingTurns(1)
        assert(app.input.isDown(GLFW_KEY_W))
      }
      GlfwTestInput.key(window, GLFW_KEY_F11, GLFW_PRESS)
      awaitThat("full screen")(window.isFullScreen && isOfMonitor(app))
      GlfwTestInput.key(window, GLFW_KEY_F11, GLFW_RELEASE)
      loadingTurns(1)
      GlfwTestInput.key(window, GLFW_KEY_F11, GLFW_PRESS)
      awaitThat("and back")(!window.isFullScreen && app.width == 120)
      glfwIconifyWindow(window.handle)
      val tellsOfIt = glfwGetPlatform() != GLFW_PLATFORM_WAYLAND
      awaitThat("put away")(window.isMinimized || !tellsOfIt)
      glfwRestoreWindow(window.handle)
      awaitThat("and back")(!window.isMinimized)
      loadingTurns(2)
      assert(app.loading.isGoingOn && !app.isWorldReady)
      glfwSetWindowShouldClose(window.handle, true)
      assert(!app.nextFrame())
    }
  }

  cardTest("full screen that is asked for before the loop comes with the first picture") { card =>
    Using.resource(windowApp(card)) { app =>
      val window = app.window.nn
      window.fullScreen()
      assert(!isOnDesktop(window) && !window.isFullScreen)
      turn(app)
      assert(isOnDesktop(window) && window.isFullScreen)
      val until = System.nanoTime() + 10_000_000_000L
      while (!isOfMonitor(app)) {
        assert(System.nanoTime() < until, s"the window is ${window.width}x${window.height}, the monitor ${window.monitor.width}x${window.monitor.height}")
        turn(app)
      }
    }
  }

  cardTest("a second car is loaded and a map is made while the first is seen: the loop waits for nothing of it") { card =>
    val file = TestCarFile.write(Path.of("target", "models", "start.gltf"))
    val executor = new TurnedExecutor
    Using.resource(windowApp(card, executor = executor, environment = sky)) { app =>
      def turnOnce(): Unit = {
        turn(app)
        executor.turned()
      }

      def awaitLoaded(): Unit = {
        val until = System.nanoTime() + 120_000_000_000L
        while (app.loading.isGoingOn) {
          assert(System.nanoTime() < until)
          turnOnce()
        }
      }

      val first = app.load(file)
      app.scene.move(first.root, Placement.at(0, -0.75, 6).pose)
      awaitLoaded()
      val second = app.load(file)
      val map = app.work("a map") { _ =>
        val from = executor.turns
        val until = System.nanoTime() + TurnedExecutor.patience * 1_000_000_000L
        while (executor.turns < from + 5 && System.nanoTime() < until) Thread.onSpinWait()
        executor.turns - from
      }
      turnOnce()
      assert(first.isLoaded && !second.isLoaded && !map.isDone && app.isWorldReady && app.loading.isGoingOn)
      awaitLoaded()
      assert(second.isLoaded && map.result.nn >= 5 && executor.givenUp == 0)

      val longest = app.watch.nn.longest
      info(f"the longest time without an answer: ${longest * 1e3}%.0f ms")
      // a turn of a card made of the processor is as long as others leave it
      assert(longest > 0 && (longest < 1 || card.driver.startsWith("llvmpipe")))
    }
  }
}

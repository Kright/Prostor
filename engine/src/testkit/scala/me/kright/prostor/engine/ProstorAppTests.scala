package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.view.{ClearNoon, Displays, Dot, Environment, TestDots}
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.tone.Screen
import me.kright.prostor.vulkan.*

import java.util.concurrent.{Executor, ForkJoinPool}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** whole programs, on every card, under validation; what one of them leaves open fails the test when it closes */
trait ProstorAppTests extends VulkanDeviceSuite {
  protected def headlessApp(card: VulkanPhysicalDevice, frames: Int = 3, run: HeadlessRun | Null = null, width: Int = 160, height: Int = 90,
                            panels: Boolean = false, start: AppSettings = AppSettings(), executor: Executor = ForkJoinPool.commonPool,
                            needs: VulkanNeeds = VulkanNeeds(), hasRays: Boolean = false, environment: Environment = ClearNoon(), hasMeshlets: Boolean = false): ProstorApp =
    new ProstorApp("test", width, height, if (run == null) new HeadlessRun(frames) else run, panels = panels, startWith = _ => start,
      validation = VulkanValidation.Core, executor = executor, needs = needs, card = sameAs(card), hasRays = hasRays, environment = environment, cache = null, hasMeshlets = hasMeshlets)

  protected def sameAs(card: VulkanPhysicalDevice)(instance: VulkanInstance): VulkanPhysicalDevice =
    instance.devices.find(_.name == card.name).get

  /** With a [[HeldExecutor]] its scene is made, and those who were called to help with the shaders have come and gone: what it holds from here on is what a test
   * asks for. */
  protected def settled(app: ProstorApp, executor: Executor): ProstorApp = {
    executor match {
      case held: HeldExecutor =>
        app.scene
        held.runAll()
      case _ => ()
    }
    app
  }

  protected def setScreen(app: ProstorApp, screen: Screen, window: Int = 0): Unit =
    app.settings = app.settings.withScreen(app.windows(window).display, screen)

  /** one turn of the loop with nothing in the picture */
  protected def emptyTurn(app: ProstorApp): Unit = {
    assert(app.nextFrame())
    app.draw(app.look(Pga3dMotor.id))(_ => ())
  }

  /** turns until the end of the run, with these dots in the picture */
  protected def showDots(app: ProstorApp, dots: ArraySeq[Dot], displays: Displays): Unit = Using.resource(new TestDots(app.glsl)(using app.device)) { pass =>
    while (app.nextFrame()) {
      val viewpoint = app.look(Pga3dMotor.id, displays)
      app.draw(viewpoint)(pass.draw(_, app.picture, app.picture.kept, viewpoint, dots))
    }
  }

  protected def shownBy(app: ProstorApp, window: Int = 0): VulkanTestPixels = VulkanTestPixels.of(app.canvas.shown(window).whole)(using app.device)
}


object ProstorAppTests {
  val straightAhead: Pga3dPoint = Pga3dPoint(0, 0, 5)
}

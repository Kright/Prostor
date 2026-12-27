package me.kright.prostor.engine

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.Displays
import me.kright.prostor.loading.{HeldExecutor, ModelLoader}
import me.kright.prostor.model.{Material, Model, SolidMesh}
import me.kright.prostor.tone.Screen
import me.kright.prostor.scene.SceneView
import me.kright.prostor.vulkan.*

import java.awt.Color
import java.lang.foreign.Arena
import java.nio.file.Path
import java.util.concurrent.{Executor, ForkJoinPool}
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Numbers of a scene in place of the light of a program. */
class AppViewSuite extends ProstorAppTests {
  private given Arena = Arena.ofAuto()

  /** one box before the eye */
  private def boxApp(card: VulkanPhysicalDevice, executor: Executor = ForkJoinPool.commonPool, inspector: Boolean = false, needs: VulkanNeeds = VulkanNeeds(),
                     isAtOnce: Boolean = true): ProstorApp = {
    val app = settled(new ProstorApp("test", 160, 90, new HeadlessRun(1000, loadsAtOnce = isAtOnce), inspector = inspector, validation = VulkanValidation.Core,
      card = sameAs(card), executor = executor, needs = needs, cache = null), executor)
    val model = Model(SolidMesh.box("box", ModelLoader.magentaBox.box), Material("box"))
    app.scene.add(app.scene.load(model), Pga3dTranslator.addVector(Pga3dVector(0, -0.75, 6)).toMotor)
    app
  }

  private def turn(app: ProstorApp): VulkanTestPixels = {
    assert(app.nextFrame())
    app.draw(app.look(Pga3dMotor.id))(_ => ())
    shownBy(app)
  }

  private def middleOf(shown: VulkanTestPixels): Seq[Int] = shown.rgba(78, 48).take(3)

  private def bytesOf(view: SceneView, stop: Int): Seq[Int] = {
    val color = view.stops(stop)
    Seq(color.red, color.green, color.blue).map(share => Math.round(255 * share).toInt)
  }

  private def isNear(a: Seq[Int], b: Seq[Int]): Boolean = a.zip(b).forall((x, y) => Math.abs(x - y) <= 1)

  cardTest("the light is shown while the shaders of the first view are made, then numbers by one line, whatever the exposure is, then the same light") { card =>
    val executor = new HeldExecutor
    Using.resource(boxApp(card, executor, isAtOnce = false)) { app =>
      turn(app)
      executor.runAll()
      val lit = turn(app)
      assert(!app.report.contains("view"))

      app.view = SceneView.Overdraw
      for (_ <- 0 until 3) assert(turn(app).bytes.sameElements(lit.bytes))
      executor.runAll()
      turn(app)
      executor.runAll()
      val numbers = turn(app)
      assert(isNear(middleOf(numbers), bytesOf(SceneView.Overdraw, stop = 1)), middleOf(numbers))
      assert(numbers.rgba(2, 2).take(3) == Seq(0, 0, 0))
      assert(app.report.contains("view"))

      val exposure = app.exposure
      app.exposure = 100 * exposure
      assert(turn(app).bytes.sameElements(numbers.bytes))
      app.exposure = exposure

      app.view = SceneView.Versions
      assert(isNear(middleOf(turn(app)), bytesOf(SceneView.Versions, stop = 0)), "another view is there at once")
      app.view = null
      assert(turn(app).bytes.sameElements(lit.bytes))
      assert(app.scene.views.numbers == null)
    }
  }

  cardTest("a view goes on through other samples, sizes and windows") { card =>
    Using.resource(boxApp(card)) { app =>
      app.view = SceneView.Overdraw
      val blue = bytesOf(SceneView.Overdraw, stop = 1)
      turn(app)
      val start = app.settings
      for (settings <- ArraySeq(start, start.copy(samples = 1), start.copy(scale = 0.5), start.copy(scale = 2, border = 16), start.copy(color = VulkanFormat.B10G11R11Float))) {
        app.settings = settings
        for (_ <- 0 until 3) turn(app)
        assert(app.drawnSettings == settings && isNear(middleOf(shownBy(app)), blue), settings)
      }
      app.addWindow(160, 90)
      assert(app.nextFrame())
      app.draw(app.look(Pga3dMotor.id, Displays.row(2, width = 0.6, height = 0.34, distance = 0.7)))(_ => ())
      val both = ArraySeq(shownBy(app), shownBy(app, window = 1))
      assert(both.map(window => window.all.count((x, y) => isNear(window.rgba(x, y), blue))).forall(_ > 50))
    }
  }

  cardTest("a png of a window of an HDR screen has the colours of the view, as a plain window shows them") { card =>
    Using.resource(boxApp(card)) { app =>
      app.view = SceneView.Overdraw
      setScreen(app, Screen(VulkanSignal.Hdr10, white = 200, peak = 1000))
      for (_ <- 0 until 2) {
        assert(app.nextFrame())
        app.draw(app.look(Pga3dMotor.id))(_ => ())
      }
      val file = Path.of("target", "pictures", "view-hdr.png")
      app.savePng(file)
      val saved = new Color(ImageIO.read(file.toFile).getRGB(78, 48))
      assert(app.canvas.shown(0).info.format != VulkanFormat.Rgba8 && isNear(Seq(saved.getRed, saved.getGreen, saved.getBlue), bytesOf(SceneView.Overdraw, stop = 1)), saved)
    }
  }

  cardTest("a view that this card has not is refused with the reason, and the panel tells it; the others are offered") { card =>
    Using.resource(boxApp(card, inspector = true, needs = VulkanNeeds(without = Set(VulkanFeature.Barycentrics)))) { app =>
      val message = intercept[IllegalArgumentException](app.view = SceneView.Triangles).getMessage.nn
      assert(message.contains("Triangles") && message.contains(VulkanFeature.Barycentrics.vulkanName) && app.view == null, message)
      turn(app)
      app.inspecting.nn.show(AppPanel.Scene)
      app.view = SceneView.Lamps
      for (_ <- 0 until 3) turn(app)
      assert(app.scene.views.numbers != null)
    }
  }
}

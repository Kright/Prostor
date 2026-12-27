package me.kright.prostor.engine

import imgui.ImGui
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.engine.panel.LoadingPanel
import me.kright.prostor.view.Displays
import me.kright.prostor.loading.HeldExecutor

import java.nio.file.Path
import scala.util.Using

class LoadingPanelSuite extends ProstorAppTests {
  cardTest("the panel is in the middle of the middle display while something is made, over all if it is alone, and gone with the last of it") { card =>
    val executor = new HeldExecutor
    val run = new HeadlessRun(frames = 1000, loadsAtOnce = false)
    Using.resource(headlessApp(card, run = run, width = 900, height = 300, panels = true, executor = executor)) { app =>
      val panel = new LoadingPanel(app)

      /** columns with anything in them */
      def shown(displays: Int, isAlone: Boolean = false, turns: Int = 2): Seq[Int] = {
        for (_ <- 0 until turns) {
          assert(app.nextFrame())
          panel.draw(isAlone)
          app.draw(app.look(Pga3dMotor.id, Displays.row(displays, width = 0.6, height = 0.6, distance = 0.7)))
        }
        val pixels = shownBy(app)
        (0 until 900).filter(x => (0 until 300 by 3).exists(y => pixels.rgba(x, y).take(3).exists(_ > 8)))
      }

      assert(shown(displays = 3).isEmpty)
      app.work("a track") { progress => progress(1, 4) }
      app.work("its sound")(_ => ())
      assert(shown(displays = 3, turns = 1).nonEmpty, "in the first picture already")
      val ofThree = shown(displays = 3)
      assert(ofThree.min > 300 && ofThree.max < 600 && Math.abs(ofThree.min + ofThree.max - 900) < 8 && ofThree.size > 100)
      val ofTwo = shown(displays = 2)
      assert(ofTwo.min > 450 && Math.abs(ofTwo.min + ofTwo.max - 1350) < 8, "of two the right one")
      val ofOne = shown(displays = 1)
      assert(ofOne.size > ofThree.size && ofOne.size < 700)

      app.scene
      assert(shown(displays = 1).size == 900 && shown(displays = 1, isAlone = true).size < 700)
      app.savePng(Path.of("target", "pictures", "loading-panel.png"))
      executor.runAll()
      assert(app.nextFrame() && !app.loading.isGoingOn)
      app.draw(app.look(Pga3dMotor.id))
    }
    Using.resource(headlessApp(card, run = new HeadlessRun(frames = 9, loadsAtOnce = false), executor = executor)) { app =>
      val panel = new LoadingPanel(app)
      panel.draw()
      app.work("a track")(_ => ())
      assert(intercept[IllegalStateException](panel.draw()).getMessage.nn.contains("panels = true"))
    }
  }

  cardTest("on a monitor of a large scale the title is twice as large as at one, and stays in the panel") { card =>
    val run = new HeadlessRun(frames = 1000, loadsAtOnce = false)

    /** columns of letters of the title, which are white and higher than all else */
    def title(scale: Float): Seq[Int] = Using.resource(headlessApp(card, run = run, width = 900, height = 300, panels = true, executor = new HeldExecutor)) { app =>
      ImGui.getStyle.setFontScaleDpi(scale)
      val panel = new LoadingPanel(app, "The islands")
      app.work("a track")(_ => ())
      for (_ <- 0 until 2) {
        assert(app.nextFrame())
        panel.draw()
        app.draw(app.look(Pga3dMotor.id))
      }
      val pixels = shownBy(app)
      (0 until 900).filter(x => (0 until 150).exists(y => pixels.rgba(x, y).take(3).forall(_ > 200)))
    }

    val (small, large) = (title(1f), title(2f))
    val ratio = (large.max - large.min).toDouble / (small.max - small.min)
    assert(ratio > 1.8 && ratio < 2.2)
  }
}

package me.kright.prostor.editor

import imgui.ImGui
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.AppWindowTests

import java.nio.file.{Files, Path}
import scala.util.Using

/** With the mouse of the display. All such tests are here: suites run side by side, and a display has one mouse. */
class EditorWindowSuite extends EditorTests, AppWindowTests {
  /** a post on a slab */
  private def yard(): Path = Files.writeString(newFolder().resolve("yard.jsonl"),
    """{"layout":1}
      |{"thing":"post","box":[1,1,1],"at":[0,0,0]}
      |{"thing":"slab","box":[40,0.2,40],"at":[0,-0.2,0]}
      |""".stripMargin)

  cardTest("in a window: a click on a thing, on Object and on Move, then X, 2 and a click: the pointer is held from the bar on, and the thing goes 2 m") { card =>
    Using.resource(windowApp(card, inspector = true, environment = ModelLight.newSky)) { app =>
      val window = new EditorWindow(app, yard())
      val post = window.onScreen(Pga3dPoint(0, 0.5, 0))
      var isHeld = false
      window.beside("ScreenMouse", Seq(post, window.onScreen(260, 11), window.onScreen(260, 37), "x2", "click")) {
        isHeld ||= window.desk.isBusy && app.input.capturesMouse
        !window.desk.isBusy
      }
      assert(isHeld && !app.input.capturesMouse && window.desk.scene.lastStep.nn == "move post", window.story)
      assert((window.desk.scene.layout.thing("post").at - Pga3dPoint(2, 0, 0)).norm < 1e-9)
    }
  }

  cardTest("a file is opened by the menu, a part of its name and Enter, which does not answer the question that comes; the window has the name of what is open") { card =>
    val file = yard()
    Files.writeString(file.resolveSibling("street.jsonl"), "{\"layout\":1}\n")
    Using.resource(windowApp(card, inspector = true, environment = ModelLight.newSky)) { app =>
      val window = new EditorWindow(app, file)
      window.beside("ScreenMouse", Seq(window.onScreen(Pga3dPoint(0, 0.5, 0)), "x\n", window.onScreen(25, 11), window.onScreen(40, 56), "street\n"))(window.editor.menu.isOpen && !window.editor.files.isOpen)
      assert(window.desk.hasChanges && window.titleSeen == s"* yard.jsonl – ${app.title}", window.story)
      window.beside("ScreenMouse", Seq("without\n"))(window.editor.desk.name == "street.jsonl")
      window.turnUntil(!window.desk.isBusy)
      assert(!window.editor.menu.isOpen && window.titleSeen == s"street.jsonl – ${app.title}", window.story)
    }
  }

  cardTest("the panel has the width that suits the window of now, however narrow that was before, until its edge is dragged") { card =>
    Using.resource(windowApp(card, inspector = true, environment = ModelLight.newSky)) { app =>
      val window = new EditorWindow(app, yard())
      for ((width, height) <- Seq((400, 300), (1500, 800), (500, 700), (1500, 800))) {
        window.resize(width, height)
        val suited = Math.min(28.0 * ImGui.getFontSize, width / 2.0)
        assert(Math.abs(window.editor.axes.right - suited) <= 1, s"$width")
      }
      val edge = app.width - window.editor.axes.right
      window.beside("ScreenMouse", Seq(window.onScreen(edge, 500), s"to:${window.onScreen(edge - 150, 500)}"))(until = true)
      val dragged = window.editor.axes.right
      assert(Math.abs(dragged - (app.width - edge + 150)) <= 4, window.story)
      window.resize(1300, 700)
      assert(window.editor.axes.right == dragged)
      window.resize(400, 300)
      assert(window.editor.axes.right <= 400)
      window.resize(1500, 800)
      assert(window.editor.axes.right == dragged)
    }
  }

  cardTest("another program drags two files into the window by the mouse, with spaces and Cyrillic letters in their names: they stand where it let them go") { card =>
    val cars = Seq("красная машина.gltf", "car 100%.gltf").map(name => Files.copy(carFile(), newFolder().resolve(name)))
    Using.resource(windowApp(card, inspector = true, environment = ModelLight.newSky)) { app =>
      val window = new EditorWindow(app, yard())
      val target = Pga3dPoint(-4, 0, 3)
      window.beside("FileDragger", window.onScreen(target).split(',').toSeq ++ cars.map(_.toString))(until = !window.desk.isBusy && !app.loading.isGoingOn)
      val layout = window.desk.scene.layout
      val things = window.desk.chosen.names.map(layout.thing(_))
      assert(things.size == 2 && (things(0).at - target).norm < 0.1, s"$things ${window.editor.status.text}")
      assert(things.map(thing => layout.fileOf(layout.model(thing.model.nn)).toString) == cars.map(_.toAbsolutePath.toString))
    }
  }
}

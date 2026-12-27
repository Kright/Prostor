package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.ImGuiKey
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.scenefile.{Layout, LayoutModel, LayoutThing}
import org.lwjgl.glfw.GLFW.*

import java.awt.image.BufferedImage
import java.nio.file.{Files, Path}
import scala.util.Using

/** `editor/run yard.jsonl`: section 1 of docs/editor.md played through, and what must not be lost */
class SceneDeskSuite extends EditorTests {
  private def deskOf(hand: EditorHand): SceneDesk = hand.editor.desk.asInstanceOf[SceneDesk]

  private def activeOf(hand: EditorHand): LayoutThing = deskOf(hand).scene.layout.thing(deskOf(hand).chosen.active.nn)

  private def add(hand: EditorHand, model: String, at: Pga3dPoint): Unit = {
    hand.press(KeyChord.shift(GLFW_KEY_A))
    hand.choose(model)
    hand.aim(at)
    hand.turn(3)
    hand.click()
  }

  /** a folder with a car */
  private def shelf(): Path = {
    val folder = newFolder()
    Files.createDirectory(folder.resolve("props"))
    Files.copy(carFile(), folder.resolve("props/car.gltf"))
    folder
  }

  /** by one view and without panels */
  private def pictureOf(hand: EditorHand): BufferedImage = {
    deskOf(hand).chosen.choose(scala.collection.immutable.ArraySeq.empty)
    deskOf(hand).panel.isOpen = false
    hand.look(from = Pga3dPoint(-6, 6, 14), to = Pga3dPoint(0, 0.5, 0))
    hand.turn(500)
    hand.shown
  }

  private def differing(a: BufferedImage, b: BufferedImage): Int =
    (for (x <- 0 until a.getWidth; y <- 0 until a.getHeight) yield (a.getRGB(x, y), b.getRGB(x, y))).count(differs(_, _))

  private def differs(one: Int, other: Int): Boolean = Seq(0, 8, 16).exists(shift => Math.abs((one >> shift & 255) - (other >> shift & 255)) > 8)

  cardTest("without perspective, from the top and from the side, a thing is put, chosen and moved where the mouse is") { card =>
    val folder = shelf()
    editing(card, folder.resolve("yard.jsonl"), models = folder.resolve("props")) { hand =>
      hand.turn(3)
      hand.look(from = Pga3dPoint(-6, 6, 14), to = Pga3dPoint(0, 0.5, 0))
      hand.press(GLFW_KEY_KP_7)
      hand.turn(20)
      assert(hand.editor.axes.name == "Top Orthographic")
      add(hand, "car.gltf", at = Pga3dPoint(2, 0, 3))
      val put = activeOf(hand)
      assert(Math.abs(put.at.x - 2) < 0.05 && Math.abs(put.at.y) < 0.05 && Math.abs(put.at.z - 3) < 0.05, put)
      hand.press(KeyChord.alt(GLFW_KEY_A))
      hand.click(Pga3dPoint(2, 0, 3))
      assert(activeOf(hand).name == put.name)

      hand.press(GLFW_KEY_KP_1)
      hand.turn(20)
      hand.aim(Pga3dPoint(2, 0, 3))
      hand.press(GLFW_KEY_G)
      hand.aim(Pga3dPoint(3, 1, 3))
      hand.turn(2)
      hand.click()
      val moved = activeOf(hand)
      assert(Math.abs(moved.at.x - put.at.x - 1) < 0.03 && Math.abs(moved.at.y - put.at.y - 1) < 0.03 && Math.abs(moved.at.z - put.at.z) < 0.03, moved)
    }
  }

  cardTest("a yard from nothing: added, copied, moved, turned, saved; the file is read as it was built and gives the same picture") { card =>
    val folder = shelf()
    val file = folder.resolve("yard.jsonl")
    var built: BufferedImage | Null = null
    editing(card, file, models = folder.resolve("props")) { hand =>
      hand.turn(3)
      assert(!Files.exists(file) && !deskOf(hand).hasChanges)
      hand.look(from = Pga3dPoint(-6, 6, 14), to = Pga3dPoint(0, 0.5, 0))
      add(hand, "car.gltf", at = Pga3dPoint(0, 0, 4))
      hand.press(KeyChord.shift(GLFW_KEY_D))
      Seq(GLFW_KEY_Z, GLFW_KEY_MINUS, GLFW_KEY_5, GLFW_KEY_ENTER).foreach(hand.press(_))
      Seq(GLFW_KEY_R, GLFW_KEY_Y, GLFW_KEY_3, GLFW_KEY_0, GLFW_KEY_ENTER).foreach(hand.press(_))
      Seq(GLFW_KEY_S, GLFW_KEY_PERIOD, GLFW_KEY_5, GLFW_KEY_ENTER).foreach(hand.press(_))
      val second = activeOf(hand)
      assert(Math.abs(second.at.z + 1) < 0.05 && second.scale == 0.5 && Math.abs(Math.abs(second.yaw) - Math.PI / 6) < 1e-4, second)
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      assert(hand.editor.status.text.startsWith("saved, 3 things"))
      built = pictureOf(hand)
    }
    val lines = Files.readString(file).linesIterator.toSeq
    assert(lines.count(_.startsWith("{\"thing\":\"car-")) == 2 && lines.count(_.contains("\"file\":\"props/car.gltf\"")) == 1)
    editing(card, file) { hand =>
      hand.turn(3)
      assert(differing(pictureOf(hand), built.nn) < 50)
    }
  }

  cardTest("the street of the examples: its car is chosen by a click, moved and saved, and given back the file is the same to the letter") { card =>
    val street = Path.of("../yard/blockout.jsonl")
    if (!Files.exists(street)) cancel("no sources here")
    val folder = newFolder()
    val file = Files.createDirectory(folder.resolve("yard")).resolve("blockout.jsonl")
    Files.copy(street, file)
    Files.copy(Path.of("../drift/roadster.glb"), Files.createDirectory(folder.resolve("drift")).resolve("roadster.glb"))
    val before = Files.readString(file)
    editing(card, file) { hand =>
      hand.turn(3)
      hand.look(from = Pga3dPoint(-8, 5, 14), to = Pga3dPoint(-1.5, 0.5, 5.5))
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      assert(Files.readString(file) == before)

      val car = deskOf(hand).scene.layout.thing("car")
      hand.click(car.at + Pga3dVector(0, 0.6, 0))
      assert(activeOf(hand).name == "car")
      Seq(GLFW_KEY_G, GLFW_KEY_X, GLFW_KEY_2, GLFW_KEY_ENTER).foreach(hand.press(_))
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      val moved = Layout.read(file).thing("car")
      assert(Math.abs(moved.at.x - car.at.x - 2) < 1e-9 && moved.at.y == car.at.y && moved.at.z == car.at.z && moved.yaw == car.yaw, moved)

      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      assert(Files.readString(file) == before)
    }
  }

  cardTest("work is not lost without a question: End with changes, a file that another program has written meanwhile, a folder that is gone") { card =>
    val folder = shelf()
    val file = folder.resolve("yard.jsonl")
    editing(card, file, models = folder) { hand =>
      hand.turn(3)
      val desk = deskOf(hand)
      add(hand, "place without", at = Pga3dPoint(2, 0, 2))
      hand.press(KeyChord.ctrl(GLFW_KEY_Q))
      assert(hand.editor.menu.isOpen && !hand.editor.isOver)
      hand.choose("go on")
      assert(!hand.editor.isOver && desk.hasChanges)

      val other = Layout.empty(folder).withThing(LayoutThing("other", null, at = Pga3dPoint(1, 0, 1)))
      other.write(file)
      hand.turn(30)
      assert(desk.scene.layout.things.size == 2, "what is not saved is not replaced")
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      hand.choose("read it anew")
      assert(desk.scene.layout.text == other.text && !desk.hasChanges)
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(desk.scene.layout.things.size == 2 && desk.hasChanges)

      other.withThing(LayoutThing("third", null, at = Pga3dPoint(0, 0, 1))).write(file)
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      hand.choose("write over")
      assert(Files.readString(file) == desk.scene.layout.text && !desk.hasChanges)

      other.write(file)
      hand.turn(30)
      assert(desk.scene.layout.text == other.text, "without changes it is read by itself")
      Files.writeString(file, "{\"layout\":1}\n{\"thing\":\"cut")
      hand.turn(30)
      assert(desk.scene.layout.text == other.text && hand.editor.status.text.contains("cannot be read"))

      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      Files.delete(file)
      Files.move(folder, folder.resolveSibling(s"${folder.getFileName}-gone"))
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      assert(hand.editor.status.text.startsWith("not saved") && desk.hasChanges)
      hand.press(KeyChord.ctrl(GLFW_KEY_Q))
      hand.choose("save and quit")
      assert(!hand.editor.isOver && desk.hasChanges)
      hand.press(KeyChord.ctrl(GLFW_KEY_Q))
      hand.choose("quit without")
      assert(hand.editor.isOver)
    }
  }

  cardTest("what is chosen has a box around it, a place without a model a mark; on a laptop Alt with the left button turns the camera and chooses nothing") { card =>
    val folder = shelf()
    val layout = Layout.empty(folder).withThing(LayoutThing("start", null, at = Pga3dPoint(2, 0, 0)))
      .withModel(LayoutModel("car", "props/car.gltf")).withThing(LayoutThing("taxi", "car", at = Pga3dPoint(0, 0, 0)))
    val file = folder.resolve("yard.jsonl")
    layout.write(file)
    Using.resource(new EditorHand(sameAs(card), EditorOptions(file, folder, isLaptop = true))) { hand =>
      hand.turn(3)
      val desk = deskOf(hand)
      val bare = pictureOf(hand)
      desk.states.hide("start")
      hand.turn(2)
      assert(differing(hand.shown, bare) > 20)
      desk.states.showAll()
      desk.hands.shown = ShownHandles.None
      desk.chosen.choose(scala.collection.immutable.ArraySeq("taxi"))
      hand.turn(2)
      assert(differing(hand.shown, bare) > 100)

      desk.chosen.choose(scala.collection.immutable.ArraySeq.empty)
      val before = hand.editor.camera.orbit.view
      hand.x = 200
      hand.y = 100
      hand.holding(GLFW_KEY_LEFT_ALT)(hand.dragging(GLFW_MOUSE_BUTTON_LEFT) {
        hand.turn()
        hand.x = 800
        hand.y = 500
        hand.turn()
      })
      assert(hand.editor.camera.orbit.view.yaw != before.yaw && desk.chosen.isEmpty)
    }
  }

  cardTest("a rectangle and a menu are where the mouse is, whatever the scale of the picture") { card =>
    editing(card, shelf().resolve("yard.jsonl")) { hand =>
      deskOf(hand).panel.isOpen = false
      hand.app.settings = hand.app.settings.copy(scale = 0.5)
      hand.turn(500)
      val before = hand.shown
      def changed: Seq[(Int, Int)] = {
        val (now, underBar) = (hand.shown, 30)
        for (x <- 0 until 960; y <- underBar until 500 if differs(now.getRGB(x, y), before.getRGB(x, y))) yield (x, y)
      }
      assert(hand.app.width == 480)
      hand.x = 100
      hand.y = 60
      hand.dragging(GLFW_MOUSE_BUTTON_LEFT) {
        hand.turn()
        hand.x = 200
        hand.y = 150
        hand.turn(2)
        val pixels = changed
        assert(Math.abs(pixels.map(_._1).min - 200) <= 2 && Math.abs(pixels.map(_._1).max - 400) <= 2 && Math.abs(pixels.map(_._2).max - 300) <= 2)
      }
      hand.press(GLFW_KEY_Z)
      hand.turn(2)
      assert(Math.abs(changed.map(_._1).min - 400) < 30)
    }
  }

  test("what stands after the name of the program") {
    def of(options: String*): EditorOptions | Null = EditorOptions.of(scala.collection.immutable.ArraySeq.from(options))

    assert(of("a/yard.jsonl").nn == EditorOptions(Path.of("a/yard.jsonl"), models = null, isLaptop = false))
    assert(of("--models", "props", "yard.jsonl", "--laptop").nn == EditorOptions(Path.of("yard.jsonl"), Path.of("props"), isLaptop = true))
    assert(of("yard.jsonl", "--remote").nn.isRemote && !of("yard.jsonl").nn.isRemote)
    assert(of().nn == EditorOptions(file = null, models = null, isLaptop = false) && of("--models", "props").nn == EditorOptions(file = null, Path.of("props"), isLaptop = false))
    for (wrong <- Seq(of("a.glb", "b.glb"), of("yard.jsonl", "--models"), of("--unknown"))) assert(wrong == null)
  }

  cardTest("a model that cannot be read is told with its name, its things may be moved and saved; mended, it is seen") { card =>
    val folder = shelf()
    val car = folder.resolve("props/car.gltf")
    val text = Files.readString(car)
    val file = Files.writeString(folder.resolve("yard.jsonl"),
      """{"layout":1}
        |{"model":"car","file":"props/car.gltf"}
        |{"thing":"taxi","model":"car","at":[0,0,0]}
        |""".stripMargin)
    Files.delete(car)
    editing(card, file) { hand =>
      hand.turn(20)
      val desk = deskOf(hand)
      assert(desk.scene.broken.map(_.model) == Seq("car") && desk.scene.broken(0).why.getMessage.contains("car.gltf"))
      hand.press(GLFW_KEY_A)
      Seq(GLFW_KEY_G, GLFW_KEY_X, GLFW_KEY_2, GLFW_KEY_ENTER).foreach(hand.press(_))
      assert(desk.scene.layout.thing("taxi").at == Pga3dPoint(2, 0, 0))
      Files.writeString(car, text)
      hand.turn(30)
      assert(desk.scene.broken.isEmpty && desk.scene.standing.model("car") != null)
    }
  }

  cardTest("a number that is typed into the panel is a step; one that is given up by Esc is none") { card =>
    val folder = shelf()
    editing(card, folder.resolve("yard.jsonl"), models = folder) { hand =>
      hand.turn(3)
      val desk = deskOf(hand)
      add(hand, "place without", at = Pga3dPoint(2, 0, 2))
      val before = desk.scene.layout

      def key(key: Int): Unit = for (isDown <- Seq(true, false)) hand.turnWith(ImGui.getIO.addKeyEvent(key, isDown))
      def typeInto(field: Int, text: String): Unit = {
        hand.turnWith(ImGui.setWindowFocus("editor/scene"))
        for (_ <- 0 until field) key(ImGuiKey.Tab)
        hand.turnWith(ImGui.getIO.addInputCharactersUTF8(text))
      }

      typeInto(field = 2, "1.5")
      key(ImGuiKey.Enter)
      assert(activeOf(hand).at.y == 1.5 && activeOf(hand).at.x == before.thing(activeOf(hand).name).at.x)
      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(desk.scene.layout eq before)
      typeInto(field = 4, "90")
      key(ImGuiKey.Escape)
      hand.turn(2)
      assert((desk.scene.layout eq before) && (desk.scene.standing.layout eq before))
    }
  }
}

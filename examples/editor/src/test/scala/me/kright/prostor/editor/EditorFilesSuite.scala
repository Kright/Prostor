package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.ImGuiKey
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.scenefile.Layout
import me.kright.prostor.vulkan.VulkanPhysicalDevice
import org.lwjgl.glfw.GLFW.*

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** One start for many scenes: New, Open, the recent ones and Save as, and what is lost by none of them */
class EditorFilesSuite extends EditorTests {
  private val saveAs = KeyChord(GLFW_KEY_S, isCtrl = true, isShift = true)
  private val recentOnes = KeyChord(GLFW_KEY_O, isCtrl = true, isShift = true)

  private def deskOf(hand: EditorHand): SceneDesk = hand.editor.desk.asInstanceOf[SceneDesk]

  private def statusOf(hand: EditorHand): String = hand.editor.status.text

  private def isAt(hand: EditorHand, file: Path): Boolean = file.toAbsolutePath.normalize.equals(hand.editor.desk.file)

  /** a folder with `props/car.gltf`, and a scene of so many boxes in a row and two cars */
  private def yard(name: String = "yard.jsonl", boxes: Int = 1, hour: Double = 15): Path = {
    val folder = newFolder().toAbsolutePath
    Files.createDirectory(folder.resolve("props"))
    Files.copy(carFile(), folder.resolve("props/car.gltf"))
    val lines = Seq("""{"layout":1}""", s"""{"sky":{"latitude":0.8,"day":172,"hour":${hour.toInt}}}""", """{"model":"car","file":"props/car.gltf","lamps":[{"candela":100}]}""") ++
      (0 until boxes).map(i => s"""{"thing":"box-$i","box":[1,${1 + i},1],"at":[${-2 * i},0,0]}""") ++
      Seq("""{"thing":"car-1","model":"car","at":[4,0,0]}""", """{"thing":"car-2","model":"car","at":[4,0,4]}""", """{"thing":"lamp","lamp":{"candela":800},"at":[0,3,0]}""")
    Files.writeString(folder.resolve(name), lines.mkString("", "\n", "\n"))
  }

  private def settle(hand: EditorHand): Unit = {
    val until = System.nanoTime() + 20_000_000_000L
    hand.turn(3)
    while (hand.app.loading.isGoingOn) {
      assert(System.nanoTime() < until, "it takes too long")
      hand.turn()
    }
    hand.turn(3)
  }

  /** the editor of a new scene, whose window of files begins in the folder of `beside` */
  private def withNew(card: VulkanPhysicalDevice, beside: Path, recent: RecentFiles = new RecentFiles(null), width: Int = 1280, height: Int = 720)(body: EditorHand => Unit): Unit = {
    recent.add(beside)
    Using.resource(new EditorHand(sameAs(card), EditorOptions(file = null, models = null, isLaptop = false), width = width, height = height, recent = recent)) { hand =>
      hand.turn(3)
      body(hand)
    }
  }

  private def addBox(hand: EditorHand): String = {
    hand.press(KeyChord.shift(GLFW_KEY_A))
    hand.choose("cube")
    hand.aim(Pga3dPoint(0, 0, 3))
    hand.turn(2)
    hand.click()
    deskOf(hand).chosen.active.nn
  }

  private def answer(hand: EditorHand, path: String): Unit = {
    hand.turn(3)
    hand.writeInPanel(path)
    hand.pressInPanel(ImGuiKey.Enter)
    hand.turn(3)
  }

  private def open(hand: EditorHand, path: String): Unit = {
    hand.press(KeyChord.ctrl(GLFW_KEY_O))
    answer(hand, path)
  }

  /** goes over the window until a line of this name is under it, and clicks */
  private def click(hand: EditorHand, name: String, times: Int = 1): Unit = {
    val (bar, files) = (new BarHand(hand), hand.editor.files)
    val places = for (x <- Iterator(330, 930, 380, 450, 560, 700, 830, 860); y <- 720 to 60 by -9) yield (x, y)
    while (files.under != name) {
      assert(places.hasNext, s"no line $name")
      val (x, y) = places.next()
      bar.move(x, y)
    }
    // apart from the click before, or it would be the third of three
    hand.turn(20)
    for (_ <- 0 until times; isDown <- Seq(true, false)) hand.turnWith(ImGui.getIO.addMouseButtonEvent(0, isDown))
    hand.turn(4)
  }

  cardTest("a start without a file is a new scene with light, in which one adds at once; Save asks for a name, gives it the ending, and Quit with Save goes the same way") { card =>
    val folder = yard().getParent.nn
    val recent = new RecentFiles(folder.resolve("recent"))
    withNew(card, folder.resolve("yard.jsonl"), recent) { hand =>
      assert(hand.editor.desk.file == null && !hand.editor.desk.hasChanges && hand.editor.windowTitle == "a new scene – editor")
      assert(deskOf(hand).scene.layout.things.keySet == Set("slab") && deskOf(hand).scene.layout.sky != null)
      val box = addBox(hand)
      assert(hand.editor.windowTitle == "* a new scene – editor")
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      assert(hand.editor.files.isOpen && deskOf(hand).hasChanges)
      hand.pressInPanel(ImGuiKey.Escape)
      assert(!hand.editor.files.isOpen && deskOf(hand).hasChanges && !deskOf(hand).isBusy)

      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      answer(hand, "no/such/night")
      assert(hand.editor.files.isOpen && hand.editor.files.complaint.startsWith("there is no folder"))
      hand.pressInPanel(ImGuiKey.Escape)

      hand.press(KeyChord.ctrl(GLFW_KEY_Q))
      hand.choose("save and quit")
      assert(!hand.editor.isOver && hand.editor.files.isOpen)
      answer(hand, "night")
      val saved = folder.resolve("night.jsonl")
      assert(hand.editor.isOver && Layout.read(saved).things.contains(box) && isAt(hand, saved) && hand.editor.windowTitle == "night.jsonl – editor")
    }
    assert(new RecentFiles(folder.resolve("recent")).there.map(FileNames.nameOf) == Seq("night.jsonl", "yard.jsonl"))
  }

  cardTest("what is not saved is asked about before New, Open, a recent one and a scene that is dropped: saved, left or gone back to") { card =>
    val (first, second) = (yard(), yard("other.jsonl", boxes = 2))
    withNew(card, second) { hand =>
      open(hand, first.toString)
      assert(isAt(hand, first) && statusOf(hand).contains("The menus") && deskOf(hand).scene.lastStep == null)
      val ways = Seq[(String, () => Unit, () => Boolean)](
        ("begin a new one", () => hand.press(KeyChord.ctrl(GLFW_KEY_N)), () => hand.editor.desk.file == null),
        ("open another", () => open(hand, second.toString), () => isAt(hand, second)),
        ("open another", () => {
          hand.press(recentOnes)
          hand.choose("other")
        }, () => isAt(hand, second)),
        ("open another", () => {
          hand.dropped = ArraySeq(second.toString)
          hand.turn()
        }, () => isAt(hand, second)))
      for ((what, go, isThere) <- ways) {
        val before = Files.readString(first)
        open(hand, first.toString)
        val box = addBox(hand)
        go()
        assert(hand.editor.menu.isOpen && isAt(hand, first), what)
        save(hand, "question")
        hand.choose("go on")
        assert(isAt(hand, first) && deskOf(hand).scene.layout.things.contains(box) && deskOf(hand).hasChanges)
        go()
        hand.choose(s"$what without it")
        hand.turn(2)
        assert(isThere() && !hand.editor.desk.hasChanges && Files.readString(first) == before, what)

        open(hand, first.toString)
        val kept = addBox(hand)
        go()
        hand.choose(s"save and $what")
        hand.turn(2)
        assert(isThere() && Layout.read(first).things.contains(kept), what)
      }
      val bar = new BarHand(hand)
      bar.goTo("File", "Open recent", "yard.jsonl")
      hand.turn(3)
      save(hand, "recent")
      bar.press()
      hand.turn(2)
      assert(isAt(hand, first) && hand.editor.inHand == null)
      val kept = addBox(hand)
      open(hand, first.toString)
      hand.choose("save and open")
      hand.turn(2)
      assert(isAt(hand, first) && deskOf(hand).scene.layout.things.contains(kept) && !hand.editor.desk.hasChanges, "the same file is read after it is saved")
    }
  }

  cardTest("a model that is looked at is among the recent files, dropped ones too, with its kind and folder; a new scene begins where the last scene was") { card =>
    val (scene, dropped) = (yard(), carFile().toAbsolutePath.normalize)
    val (car, list) = (scene.resolveSibling("props/car.gltf"), scene.resolveSibling("recent"))
    withNew(card, scene, new RecentFiles(list)) { hand =>
      open(hand, car.toString)
      hand.dropped = ArraySeq(dropped.toString)
      hand.turn(2)
      hand.press(recentOnes)
      hand.turn(2)
      save(hand, "recent-models")
      val offered = hand.editor.menu.offered
      assert(offered.map(_.name) == Seq("car.gltf", "car.gltf", "yard.jsonl"))
      assert(offered.map(_.hint.takeRight(5)) == Seq("model", "model", "scene") && offered(1).hint.endsWith("props  model"))
      hand.write("props model")
      hand.press(GLFW_KEY_ENTER)
      hand.turn(2)
      assert(isAt(hand, car) && new RecentFiles(list).there.map(_.toString) == Seq(car, dropped, scene).map(_.toString))
    }
    Using.resource(new EditorHand(sameAs(card), EditorOptions(file = null, models = null, isLaptop = false), recent = new RecentFiles(list))) { hand =>
      hand.turn(2)
      assert(hand.editor.desk.folder.equals(scene.getParent))
    }
  }

  cardTest("a start on nothing that was ever open has no recent file, and says so") { card =>
    Using.resource(new EditorHand(sameAs(card), EditorOptions(file = null, models = null, isLaptop = false))) { hand =>
      hand.turn(2)
      hand.press(recentOnes)
      assert(!hand.editor.menu.isOpen && statusOf(hand).startsWith("no file was opened yet"))
    }
  }

  cardTest("a scene that is broken or gone is told in the window of files, and what is open stays") { card =>
    val (first, broken) = (yard(), Files.writeString(newFolder().resolve("broken.jsonl"), "{\"layout\":1}\n{\"thing\":\"cut"))
    withNew(card, first) { hand =>
      open(hand, first.toString)
      val desk = hand.editor.desk
      open(hand, broken.toAbsolutePath.toString)
      assert(hand.editor.files.isOpen && hand.editor.files.complaint.contains("line 2") && (hand.editor.desk eq desk))
      answer(hand, "nothing-of-this-name.jsonl")
      assert(hand.editor.files.isOpen && hand.editor.files.complaint.startsWith("there is no file"))
      hand.pressInPanel(ImGuiKey.Escape)
      hand.dropped = ArraySeq(broken.toString)
      hand.turn(2)
      assert(!hand.editor.menu.isOpen && statusOf(hand).contains("line 2") && (hand.editor.desk eq desk))
      addBox(hand)
      hand.press(GLFW_KEY_G)
      hand.dropped = ArraySeq(first.toString)
      hand.turn()
      hand.press(GLFW_KEY_ESCAPE)
      assert(!hand.editor.menu.isOpen && statusOf(hand).startsWith("not taken") && (hand.editor.desk eq desk))
      hand.dropped = ArraySeq(first.toString)
      hand.press(KeyChord.shift(GLFW_KEY_A))
      assert(hand.editor.menu.isOpen && (hand.editor.desk eq desk), "it is asked about the box")
    }
  }

  cardTest("in the window of files: folders by a double click, up by the way to them, a file by a double click, by a part of its name with the arrows, and by a path that is pasted; keys and clicks come to nothing else") { card =>
    val first = yard()
    val folder = first.getParent.nn
    val second = Files.copy(first, folder.resolve("street.jsonl"))
    Files.writeString(folder.resolve("notes.txt"), "no scene")
    withNew(card, first) { hand =>
      hand.press(KeyChord.ctrl(GLFW_KEY_O))
      hand.turn(4)
      val before = hand.editor.camera.orbit.view
      hand.press(GLFW_KEY_N)
      hand.roll(3)
      assert(deskOf(hand).panel.isOpen && hand.editor.camera.orbit.view == before)
      assert(hand.editor.inHand.nn == "chooses a file")
      save(hand, "files")
      click(hand, "props", times = 2)
      click(hand, "car.gltf", times = 2)
      assert(hand.editor.desk.isInstanceOf[ModelDesk] && isAt(hand, folder.resolve("props/car.gltf")))

      hand.press(KeyChord.ctrl(GLFW_KEY_O))
      hand.turn(4)
      click(hand, FileNames.nameOf(folder))
      click(hand, "street.jsonl", times = 2)
      assert(isAt(hand, second))

      hand.press(KeyChord.ctrl(GLFW_KEY_O))
      hand.turn(4)
      hand.pressInPanel(ImGuiKey.DownArrow)
      hand.pressInPanel(ImGuiKey.DownArrow)
      hand.pressInPanel(ImGuiKey.DownArrow)
      hand.pressInPanel(ImGuiKey.UpArrow)
      hand.pressInPanel(ImGuiKey.DownArrow)
      hand.pressInPanel(ImGuiKey.Enter)
      hand.turn(3)
      assert(isAt(hand, first), "folders first, then files by name, and no notes")
      open(hand, "REET")
      assert(isAt(hand, second))

      ImGui.setClipboardText(s"\"$first\"")
      hand.press(KeyChord.ctrl(GLFW_KEY_O))
      hand.turn(4)
      hand.pressInPanel(ImGuiKey.V, isCtrl = true)
      hand.pressInPanel(ImGuiKey.Enter)
      hand.turn(3)
      assert(isAt(hand, first))

      hand.press(KeyChord.ctrl(GLFW_KEY_O))
      hand.turn(4)
      click(hand, "Cancel")
      assert(!hand.editor.files.isOpen && isAt(hand, first))
    }
  }

  cardTest("Save as into another folder: models are found from there, also in what is undone after it, another program that reads the file sees them, and another file is written over only after a question") { card =>
    val first = yard()
    val (text, there) = (Files.readString(first), newFolder().toAbsolutePath)
    val taken = Files.writeString(there.resolve("taken.jsonl"), "{\"layout\":1}\n")
    val car = first.resolveSibling("props/car.gltf").toString

    def fileOfCar(layout: Layout): String = layout.fileOf(layout.model("car")).toString

    withNew(card, first) { hand =>
      open(hand, first.toString)
      settle(hand)
      val model = deskOf(hand).scene.standing.model("car")
      val box = addBox(hand)
      hand.press(saveAs)
      answer(hand, s"$there/taken")
      assert(hand.editor.menu.isOpen && hand.editor.files.isOpen)
      hand.turn(2)
      save(hand, "write-over")
      hand.choose("choose another")
      assert(hand.editor.files.isOpen && Files.readString(taken) == "{\"layout\":1}\n" && isAt(hand, first))
      answer(hand, s"$there/moved.jsonl")
      val moved = there.resolve("moved.jsonl")
      assert(isAt(hand, moved) && !hand.editor.desk.hasChanges && Files.readString(first) == text)
      assert(fileOfCar(Layout.read(moved)) == car && Files.readString(moved).contains("\"file\":\"../"))
      assert(deskOf(hand).scene.standing.model("car") eq model, "nothing is loaded again")

      hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(!deskOf(hand).scene.layout.things.contains(box) && fileOfCar(deskOf(hand).scene.layout) == car && hand.editor.desk.hasChanges)
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      assert(fileOfCar(Layout.read(moved)) == car && !Layout.read(moved).things.contains(box))

      hand.press(saveAs)
      answer(hand, taken.toString)
      hand.choose("write over")
      hand.turn(3)
      assert(isAt(hand, taken) && fileOfCar(Layout.read(taken)) == car && !hand.editor.files.isOpen)
      open(hand, moved.toString)
      settle(hand)
      assert(deskOf(hand).scene.broken.isEmpty && deskOf(hand).scene.standing.model("car") != null)
    }
  }

  cardTest("scenes and models that are opened in turn, also while they are read, leave nothing of themselves: nodes, lamps, meshes and the memory of the card come back; the camera sees each of them whole") { card =>
    val scenes = Seq(yard("one.jsonl", boxes = 3), yard("two.jsonl", boxes = 8), yard("three.jsonl", boxes = 1))
    val car = scenes(0).resolveSibling("props/car.gltf")
    withNew(card, scenes(0), width = 640, height = 360) { hand =>
      hand.watch()
      val app = hand.app

      def counts: (Int, Int, Seq[(String, Long)]) = {
        settle(hand)
        (app.scene.roots.size, app.lights.count, app.scene.memory.map(memory => (memory.label, memory.used)))
      }
      def ownBytes: Long = app.device.allocator.heaps.map(_.ownBytes).sum

      def goThrough(isHasty: Boolean): Unit = for (file <- scenes :+ car) {
        open(hand, file.toString)
        assert(isAt(hand, file))
        if (!isHasty) {
          settle(hand)
          val corners = hand.editor.desk.box.nn.vertices.iterator.map(app.onDisplay(hand.editor.camera.viewpoint, _)).toSeq
          assert(corners.forall(place => place != null && place.x > 0 && place.x < 1 && place.y > 0 && place.y < 1), file)
        }
      }

      for (isHasty <- Seq(false, true)) goThrough(isHasty)
      hand.press(KeyChord.ctrl(GLFW_KEY_N))
      val (before, bytes) = (counts, ownBytes)
      assert(before._1 == 1 && before._2 == 0, "the slab alone")
      for (i <- 0 until 8) {
        goThrough(isHasty = i % 2 == 1)
        hand.press(KeyChord.ctrl(GLFW_KEY_N))
        assert(counts == before)
      }
      hand.press(KeyChord.ctrl(GLFW_KEY_N))
      assert(ownBytes - bytes < 4096, "32 scenes have left less than a mesh")
      assert(app.floorGrid.height == 0 && !hand.editor.desk.hasChanges)

      open(hand, scenes(1).toString)
      val desk = deskOf(hand)
      Files.writeString(scenes(1), "{\"layout\":1}\n")
      hand.turn(40)
      assert(desk.scene.layout.things.isEmpty, "a file is followed while it is open")
      open(hand, scenes(2).toString)
      Files.writeString(scenes(1), "{\"layout\":1}\n{\"thing\":\"late\",\"at\":[0,0,0]}\n")
      hand.turn(40)
      assert(!app.scene.roots.exists(_.name == "late") && deskOf(hand).scene.layout.things.contains("box-0"))
    }
  }

  private def save(hand: EditorHand, name: String): Unit = {
    hand.turn(2)
    hand.save(name)
  }
}

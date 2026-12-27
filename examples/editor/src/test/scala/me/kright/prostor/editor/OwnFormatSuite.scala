package me.kright.prostor.editor

import imgui.flag.ImGuiKey
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.importer.{TestBoxes, TestFolders}
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.scenefile.Layout
import me.kright.prostor.vulkan.VulkanPhysicalDevice
import org.lwjgl.glfw.GLFW.*

import java.nio.file.{Files, Path}
import java.util.concurrent.Executor
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Files of a format of a program, which gives the editor a reader: with it they are as glTF is, without it they are told of. */
class OwnFormatSuite extends EditorTests {
  private def deskOf(hand: EditorHand): SceneDesk = hand.editor.desk.asInstanceOf[SceneDesk]

  private def statusOf(hand: EditorHand): String = hand.editor.status.text

  /** `yard/yard.jsonl` with a crate of `yard/props/crate.boxes`, and another file, `far/shed.boxes`; each has its colour beside it */
  private def yard(): (scene: Path, crate: Path, shed: Path) = {
    val all = newFolder().toAbsolutePath.normalize
    val crate = TestBoxes.write(all.resolve("yard/props/crate.boxes"), boxes = "crate 2 2 2")
    val shed = TestBoxes.write(all.resolve("far/shed.boxes"), boxes = "shed 2 3 2", color = "0.05 0.6 0.05")
    val scene = Files.writeString(all.resolve("yard/yard.jsonl"), """{"layout":1}
      |{"sky":{"latitude":0.8,"day":172,"hour":15}}
      |{"model":"crate","file":"props/crate.boxes"}
      |{"thing":"crate-1","model":"crate","at":[0,0,0]}
      |{"thing":"slab","box":[40,0.2,40],"at":[0,-0.2,0]}
      |""".stripMargin)
    (scene = scene, crate = crate, shed = shed)
  }

  private def withEditor(card: VulkanPhysicalDevice, file: Path | Null, reader: TestBoxes | Null, recent: RecentFiles = new RecentFiles(null), copier: Executor = _.run())(body: EditorHand => Unit): Unit =
    Using.resource(new EditorHand(sameAs(card), EditorOptions(file, models = null, isLaptop = false), width = 1280, height = 720, recent = recent, copier = copier,
      readers = if (reader == null) ArraySeq.empty else ArraySeq(reader.reader))) { hand =>
      settle(hand)
      body(hand)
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

  /** into the window of files */
  private def answer(hand: EditorHand, path: Path): Unit = {
    hand.turn(3)
    hand.writeInPanel(path.toString)
    hand.pressInPanel(ImGuiKey.Enter)
    settle(hand)
  }

  private def open(hand: EditorHand, path: Path): Unit = {
    hand.press(KeyChord.ctrl(GLFW_KEY_O))
    answer(hand, path)
  }

  private def collect(hand: EditorHand, folder: Path): Unit = {
    new BarHand(hand).click("File", "Collect into a folder…")
    answer(hand, folder)
  }

  private def drop(hand: EditorHand, file: Path): Unit = {
    hand.dropped = ArraySeq(file.toString)
    hand.turn()
    settle(hand)
  }

  private def lookFromAbove(hand: EditorHand): Unit = hand.look(from = Pga3dPoint(0, 8, 14), to = Pga3dPoint(0, 0, 0))

  cardTest("it is opened from the menu, looked at and read again with what is beside it, dropped, and among the recent files, as a model of glTF is") { card =>
    val (scene, crate, shed) = yard()
    val recent = new RecentFiles(null)
    withEditor(card, scene, new TestBoxes, recent) { hand =>
      open(hand, crate)
      val looked = hand.editor.desk.asInstanceOf[ModelDesk].looked
      val middle = Pga3dPoint(0, 1, 0)
      assert(looked.file.equals(crate) && looked.failure == null && looked.box.nn.halfSize.y == 1 && isRed(hand.light(hand.app.onDisplay(hand.editor.camera.viewpoint, middle).nn)))
      hand.save("own-format-model")
      Files.writeString(TestBoxes.colorOf(crate), "0.05 0.6 0.05")
      hand.turn(20)
      settle(hand)
      assert(isGreen(hand.light(hand.app.onDisplay(hand.editor.camera.viewpoint, middle).nn)))
      drop(hand, shed)
      assert(looked.file.equals(shed) && looked.box.nn.halfSize.y == 1.5)
      drop(hand, shed.resolveSibling("shed.fbx"))
      assert(looked.file.equals(shed) && statusOf(hand).contains(".boxes, .glb and .gltf may be dropped"))

      hand.press(KeyChord(GLFW_KEY_O, isCtrl = true, isShift = true))
      assert(hand.editor.menu.offered.map(line => (line.name, line.hint.takeRight(5))) == Seq("shed.boxes" -> "model", "crate.boxes" -> "model", "yard.jsonl" -> "scene"))
      hand.choose("yard.jsonl")
      settle(hand)
      assert(scene.equals(hand.editor.desk.file) && deskOf(hand).scene.broken.isEmpty)
      open(hand, TestBoxes.colorOf(crate))
      assert(hand.editor.files.isOpen && hand.editor.files.complaint == "colour.txt is neither a scene, .jsonl, nor a model, .boxes, .glb and .gltf")
    }
  }

  cardTest("in a scene it is added and dropped, saved and read again, told to an agent, and collected with what is beside it") { card =>
    val (scene, _, shed) = yard()
    val _ = TestBoxes.write(scene.resolveSibling("props/huts/hut.boxes"), boxes = "hut 1 1 1")
    val there = scene.getParent.nn.resolveSibling("given")
    withEditor(card, scene, new TestBoxes) { hand =>
      lookFromAbove(hand)
      hand.press(KeyChord.shift(GLFW_KEY_A))
      hand.choose("hut")
      hand.aim(Pga3dPoint(-4, 0, 0))
      settle(hand)
      hand.click()
      hand.aim(Pga3dPoint(4, 0, 0))
      drop(hand, shed)
      val desk = deskOf(hand)
      assert(desk.scene.layout.things.size == 4 && desk.scene.layout.models.valuesIterator.map(_.file).toSet == Set("props/crate.boxes", "props/huts/hut.boxes", "../far/shed.boxes"))
      assert(new SceneLines(desk, new ToldLines).text(null).contains("may have: props/crate.boxes, props/huts/hut.boxes"))
      hand.save("own-format-scene")
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      collect(hand, there)
      assert(hand.editor.collector.text.contains("is collected"), hand.editor.collector.text)
    }
    assert(TestFolders.files(there).map(there.relativize(_).toString.replace('\\', '/')).toSet ==
      Set("yard.jsonl", "props/crate.boxes", "props/colour.txt", "props/huts/hut.boxes", "props/huts/colour.txt", "models/far/shed.boxes", "models/far/colour.txt"))
    for (file <- Seq(scene, there.resolve("yard.jsonl"))) withEditor(card, file, new TestBoxes) { hand =>
      assert(deskOf(hand).scene.broken.isEmpty && deskOf(hand).scene.layout.things.size == 4)
    }
  }

  cardTest("without its reader the scene opens with a placeholder and says who reads what; the file is not offered, not taken and not collected, and the scene is saved to the letter") { card =>
    val (scene, crate, shed) = yard()
    val recent = new RecentFiles(null)
    Seq(crate, scene).foreach(recent.add)
    withEditor(card, scene, reader = null, recent) { hand =>
      val desk = deskOf(hand)
      assert(desk.scene.broken.map(_.model) == Seq("crate") && desk.scene.broken(0).why.getMessage.nn.contains("nobody reads files that end so, but only .glb, .gltf"))
      lookFromAbove(hand)
      hand.save("own-format-without")
      drop(hand, shed)
      assert(statusOf(hand) == "shed.boxes is no model: .glb and .gltf may be dropped" && desk.shelf.files.isEmpty)
      hand.press(KeyChord(GLFW_KEY_O, isCtrl = true, isShift = true))
      assert(hand.editor.menu.offered.map(_.name) == Seq("yard.jsonl"))
      hand.press(GLFW_KEY_ESCAPE)
      collect(hand, scene.getParent.nn.resolveSibling("given"))
      assert(hand.editor.collector.hasFailed && Seq("crate.boxes", "nobody reads").forall(hand.editor.collector.text.contains(_)) && !Files.exists(scene.getParent.nn.resolveSibling("given")))
      assert(desk.scene.layout.text == Layout.read(scene).text)
    }
  }

  cardTest("its reader is called beside the loop when a scene is collected: one goes on meanwhile, Stop ends it at once, and a question waits for a free hand") { card =>
    val (scene, _, _) = yard()
    val (copier, reader) = (new HeldExecutor, new TestBoxes)
    val there = Files.createDirectories(scene.getParent.nn.resolveSibling("given"))
    Files.writeString(there.resolve("notes.txt"), "of somebody")
    withEditor(card, scene, reader, copier = copier) { hand =>
      val collector = hand.editor.collector
      val before = reader.reads.get
      assert(collector.collect(deskOf(hand).scene, there) == null)
      hand.turn(3)
      assert(collector.isGoingOn && reader.reads.get == before && collector.text == "yard.jsonl: its files are looked for" && hand.editor.inHand == null)
      hand.save("own-format-looked-for")
      collector.stop()
      hand.turn()
      assert(!collector.isGoingOn && collector.hasFailed && collector.text.contains("it was stopped"))
      copier.runAll()
      hand.turn(2)
      assert(!collector.isGoingOn && !hand.editor.menu.isOpen)

      assert(collector.collect(deskOf(hand).scene, there) == null)
      hand.press(GLFW_KEY_F3)
      copier.runAll()
      hand.turn(3)
      assert(reader.reads.get > before && collector.isGoingOn && collector.text.contains("when your hand is free") && hand.editor.menu.offered.size > 5)
      hand.press(GLFW_KEY_ESCAPE)
      hand.turn(2)
      assert(!collector.isGoingOn && hand.editor.menu.offered.map(_.name) == Seq("Make a folder in it", "Put it among what is there", "Choose another folder"))
      hand.choose("among")
      copier.runAll()
      hand.turn(2)
      assert(collector.text.contains("is collected") && TestFolders.files(there).size == 4)
    }
  }
}

package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.ImGuiKey
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.scenefile.Layout
import me.kright.prostor.vulkan.VulkanPhysicalDevice
import org.lwjgl.glfw.GLFW.*

import java.awt.image.BufferedImage
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import java.util.Base64
import java.util.concurrent.Executor
import javax.imageio.ImageIO
import scala.jdk.StreamConverters.*
import scala.util.Using

/** A scene that is given away, by the menu File: where to, what is asked, and that it is the same scene there. */
class EditorCollectSuite extends EditorTests {
  private val row = "Collect into a folder…"

  /** The car with its bytes and a chequered paint beside it, by names that need a percent sign. */
  private def writeCar(file: Path): Unit = {
    val text = Files.readString(carFile())
    val data = "data:application/octet-stream;base64,([^\"]*)".r
    Files.createDirectories(file.resolveSibling("paints & co"))
    Files.write(file.resolveSibling("car body.bin"), Base64.getDecoder.decode(data.findFirstMatchIn(text).get.group(1)))
    val paint = new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB)
    for (y <- 0 until 32; x <- 0 until 32) paint.setRGB(x, y, if ((x / 8 + y / 8) % 2 == 0) 0xffffff else 0x40ff40)
    ImageIO.write(paint, "png", file.resolveSibling("paints & co/50% green.png").toFile)
    Files.writeString(file, data.replaceFirstIn(text, "car%20body.bin")
      .replace("\"accessors\": [", "\"images\": [{\"uri\": \"paints%20%26%20co/50%25%20green.png\"}], \"textures\": [{\"source\": 0}],\n \"accessors\": [{\"bufferView\": 0, \"componentType\": 5126, \"count\": 8, \"type\": \"VEC2\"},")
      .replace("\"POSITION\": 0}, \"indices\": 1", "\"POSITION\": 1, \"TEXCOORD_0\": 0}, \"indices\": 2")
      .replace("\"baseColorFactor\": [0.8, 0.04, 0.04, 1]", "\"baseColorTexture\": {\"index\": 0}"))
  }

  /** `game/yards/yard.jsonl` of a car below it and one in `assets/kenney`, and a wall */
  private def yard(): (all: Path, scene: Path) = {
    val all = newFolder().toAbsolutePath
    writeCar(Files.createDirectories(all.resolve("game/yards/props")).resolve("car.gltf"))
    writeCar(Files.createDirectories(all.resolve("assets/kenney")).resolve("car.gltf"))
    val lines = Seq("""{"layout":1}""", """{"sky":{"latitude":0.8,"day":172,"hour":15}}""", """{"model":"far car","file":"../../assets/kenney/car.gltf","materials":{"rubber":{"color":[0.8,0.8,0]}}}""",
      """{"model":"car","file":"props/car.gltf"}""", """{"thing":"car-1","model":"car","at":[-3,0,0]}""", """{"thing":"car-2","model":"far car","at":[3,0,1],"yaw":0.5}""", """{"thing":"wall","box":[8,2,0.3],"at":[0,0,-3]}""")
    (all = all, scene = Files.writeString(all.resolve("game/yards/yard.jsonl"), lines.mkString("", "\n", "\n")))
  }

  private def filesOf(folder: Path): Map[String, String] = Using.resource(Files.walk(folder))(_.toScala(Seq)).filter(Files.isRegularFile(_))
    .map(file => folder.relativize(file).toString.replace('\\', '/') -> new String(Files.readAllBytes(file), UTF_8)).toMap

  private def withScene(card: VulkanPhysicalDevice, scene: Path, copier: Executor = _.run())(body: EditorHand => Unit): Unit =
    Using.resource(new EditorHand(sameAs(card), EditorOptions(scene, models = null, isLaptop = false), width = 1280, height = 720, copier = copier)) { hand =>
      hand.turn(4)
      body(hand)
    }

  private def deskOf(hand: EditorHand): SceneDesk = hand.editor.desk.asInstanceOf[SceneDesk]

  /** without the panel, which names the folder */
  private def pictureOf(hand: EditorHand): Seq[Byte] = {
    hand.press(GLFW_KEY_N)
    hand.picture
  }

  private def save(hand: EditorHand, name: String): Unit = {
    hand.turn(2)
    hand.save(name)
  }

  /** by the menu; `path` is typed in place of what is offered, null keeps that */
  private def collect(hand: EditorHand, path: String | Null): Unit = {
    new BarHand(hand).click("File", row)
    hand.turn(3)
    assert(hand.editor.files.isOpen)
    answer(hand, path)
  }

  private def answer(hand: EditorHand, path: String | Null): Unit = {
    if (path != null) hand.writeInPanel(path)
    hand.pressInPanel(ImGuiKey.Enter)
    hand.turn(3)
  }

  private def clickButton(hand: EditorHand): Unit = {
    val (bar, window) = (new BarHand(hand), hand.editor.collectWindow)
    val places = for (y <- Iterator.range(700, 500, -6); x <- Iterator(437, 841)) yield (x, y)
    hand.turn(2)
    while (!window.isButtonUnder) {
      assert(places.hasNext, "no button")
      val (x, y) = places.next()
      bar.move(x, y)
    }
    for (isDown <- Seq(true, false)) hand.turnWith(ImGui.getIO.addMouseButtonEvent(0, isDown))
    hand.turn(3)
  }

  cardTest("the collected scene is the same to the pixel once all of the old one is gone; the one that is open stays, unsaved changes are in the copy and not in its file") { card =>
    val (all, scene) = yard()
    val text = Files.readString(scene)
    var before = Seq.empty[Byte]
    withScene(card, scene) { hand =>
      before = pictureOf(hand)
      val bar = new BarHand(hand)
      bar.goTo("File", row)
      save(hand, "collect-menu")
      bar.press()
      save(hand, "collect-where")
      answer(hand, path = null)
      val there = all.resolve("game/yard")
      assert(!hand.editor.files.isOpen && !hand.editor.menu.isOpen && hand.editor.collector.text.endsWith(s"in $there"))
      assert(filesOf(there).keySet == Set("yard.jsonl") ++ Seq("props", "models/kenney").flatMap(folder => Seq("car.gltf", "car body.bin", "paints & co/50% green.png").map(name => s"$folder/$name")))
      assert(scene.equals(hand.editor.desk.file) && !hand.editor.desk.hasChanges && Files.readString(scene) == text)
      save(hand, "collected")
      clickButton(hand)
      assert(!hand.editor.collectWindow.isOpen)

      hand.press(KeyChord.shift(GLFW_KEY_A))
      hand.choose("cube")
      hand.aim(Pga3dPoint(0, 0, 3))
      hand.turn(2)
      hand.click()
      val box = deskOf(hand).chosen.active.nn
      collect(hand, path = "with a box")
      assert(Layout.read(all.resolve("game/with a box/yard.jsonl")).things.contains(box))
      assert(hand.editor.desk.hasChanges && Files.readString(scene) == text)
    }
    Files.move(all.resolve("game/yards"), all.resolve("game/yards of before"))
    Files.move(all.resolve("assets"), all.resolve("assets of before"))
    withScene(card, all.resolve("game/yard/yard.jsonl")) { hand =>
      val isSame = pictureOf(hand) == before
      assert(deskOf(hand).scene.broken.isEmpty && isSame)
    }
  }

  cardTest("a folder that is not empty is asked about: a new one in it, among what is there, over files of the same name, or another; where the scene itself lies is refused") { card =>
    val (all, scene) = yard()
    val out = Files.createDirectories(all.resolve("given"))
    Files.writeString(out.resolve("notes.txt"), "of somebody")
    withScene(card, scene) { hand =>
      def ask(): Unit = {
        collect(hand, out.toString)
        assert(hand.editor.files.isOpen && filesOf(out).contains("notes.txt"), "it goes into a folder that is there")
        answer(hand, path = null)
        assert(hand.editor.menu.isOpen && !hand.editor.files.isOpen)
      }

      ask()
      hand.choose("choose another")
      hand.turn(3)
      assert(hand.editor.files.isOpen && filesOf(out).size == 1)
      answer(hand, path = null)
      assert(filesOf(out).keySet.contains("yard/yard.jsonl"), "the name of a new one was there")

      ask()
      save(hand, "collect-question")
      hand.choose("among")
      hand.turn(2)
      assert(filesOf(out).keySet.contains("yard.jsonl") && filesOf(out)("notes.txt") == "of somebody")

      Files.writeString(out.resolve("yard.jsonl"), "an older one")
      ask()
      assert(hand.editor.menu.offered.map(_.name) == Seq("Make a folder in it", "Write over 7 of its files", "Choose another folder"))
      save(hand, "collect-write-over")
      hand.press(GLFW_KEY_ESCAPE)
      assert(filesOf(out)("yard.jsonl") == "an older one" && !hand.editor.collector.isGoingOn)
      ask()
      hand.choose("write over")
      hand.turn(2)
      assert(filesOf(out)("yard.jsonl").startsWith("{\"layout\":1}"))
      ask()
      hand.choose("make a folder")
      hand.turn(2)
      assert(filesOf(out).keySet.contains("yard-2/yard.jsonl"))

      collect(hand, scene.getParent.toString)
      answer(hand, path = null)
      assert(hand.editor.files.isOpen && hand.editor.files.complaint.contains("the scene that is open is in"))
      answer(hand, "no/such")
      assert(hand.editor.files.complaint.startsWith("there is no folder"))
      Files.delete(all.resolve("assets/kenney/car body.bin"))
      answer(hand, "late")
      assert(!hand.editor.files.isOpen && hand.editor.collector.hasFailed && hand.editor.collector.text.contains("car body.bin, which the model 'far car' needs") && !Files.exists(scene.resolveSibling("late")))
      save(hand, "collect-missing")
    }
  }

  cardTest("while it is copied one goes on, another scene is opened, a second copy waits; Stop leaves nothing, and Quit asks first") { card =>
    val (all, scene) = yard()
    val copier = new HeldExecutor
    val collector = (hand: EditorHand) => hand.editor.collector

    /** the files are found, and the copying is held */
    def beginCopying(hand: EditorHand): Unit = {
      collect(hand, path = null)
      copier.runAll()
      hand.turn()
      assert(collector(hand).isGoingOn && collector(hand).text.contains(" of "))
    }

    withScene(card, scene, copier) { hand =>
      beginCopying(hand)
      assert(hand.editor.inHand == null)
      save(hand, "collecting")
      val bar = new BarHand(hand)
      bar.click("File", row)
      assert(!hand.editor.files.isOpen, "one at a time")
      hand.press(GLFW_KEY_ESCAPE)
      hand.press(KeyChord.ctrl(GLFW_KEY_N))
      assert(hand.editor.desk.file == null && collector(hand).isGoingOn)
      clickButton(hand)
      copier.runAll()
      hand.turn(2)
      assert(collector(hand).hasFailed && collector(hand).text.contains("nothing of it is left") && !Files.exists(all.resolve("game/yard")))
      save(hand, "collect-stopped")

      hand.editor.desk.asInstanceOf[SceneDesk].scene.put(Layout.read(scene), "for the test")
      beginCopying(hand)
      hand.press(KeyChord.ctrl(GLFW_KEY_Q))
      assert(hand.editor.menu.isOpen && !hand.editor.isOver)
      hand.choose("go on")
      copier.runAll()
      hand.turn(2)
      assert(!collector(hand).isGoingOn && !collector(hand).hasFailed)

      beginCopying(hand)
      hand.press(KeyChord.ctrl(GLFW_KEY_Q))
      hand.choose("quit and give it up")
      hand.choose("quit without")
      assert(hand.editor.isOver)
    }
  }
}

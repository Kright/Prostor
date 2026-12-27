package me.kright.prostor.editor

import imgui.ImGui
import imgui.flag.ImGuiKey
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.TestCarFile
import me.kright.prostor.scenefile.{Layout, LayoutModel, LayoutThing}
import me.kright.prostor.model.Placement
import me.kright.prostor.remote.*
import me.kright.prostor.vulkan.VulkanPhysicalDevice
import org.lwjgl.glfw.GLFW.*

import java.nio.file.{Files, Path}
import java.util.concurrent.{CompletableFuture, TimeUnit}
import scala.collection.immutable.ArraySeq

/** An agent asks by HTTP and MCP, while a hand is at the keys and the mouse. */
class SceneToolsSuite extends EditorTests {
  private val yard = """{"layout":1}
    |{"thing":"back","box":[1,1,1],"at":[0,0,3],"group":"yard/far"}
    |{"thing":"front","box":[1,1,1],"at":[0,0,0],"group":"yard"}
    |{"thing":"slab","box":[40,0.2,40],"at":[0,-0.2,0]}
    |""".stripMargin

  private type Argument = String | Int | Double | Seq[Int]

  private def jsonOf(value: Argument): String = value match {
    case text: String => s"\"${text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")}\""
    case numbers: Seq[Int] => numbers.mkString("[", ",", "]")
    case number: (Int | Double) => number.toString
  }

  private final class Agent(val hand: EditorHand, patienceS: Double) {
    private val remote = hand.app.scope(new RemoteServer(hand.app, port = 0, about = hand.editor.about, beginS = 30, answerS = 60))
    hand.editor.tools(patienceS).foreach(remote.add)
    private val client = new McpClient(remote.address.nn, "2026-07-28")

    def desk: SceneDesk = hand.editor.desk.asInstanceOf[SceneDesk]

    def layout: Layout = desk.scene.layout

    def turn(times: Int = 1): Unit = for (_ <- 0 until times) {
      hand.turn()
      remote.answer(waitS = 0)
    }

    /** the answer comes while turns go on */
    def begin(tool: String, arguments: (String, Argument)*): CompletableFuture[McpAnswer] = CompletableFuture.supplyAsync(() => {
      client.call(tool, arguments.map((name, value) => s"\"$name\":${jsonOf(value)}").mkString("{", ",", "}"))
    }, task => { val _ = Thread.ofVirtual().nn.start(task) }).nn

    def end(answer: CompletableFuture[McpAnswer]): McpAnswer = {
      while (!answer.isDone) turn()
      answer.get(1, TimeUnit.SECONDS).nn
    }

    def ask(tool: String, arguments: (String, Argument)*): String = {
      val answer = end(begin(tool, arguments*))
      assert(!answer.isError, answer.text)
      answer.text
    }

    def refusal(tool: String, arguments: (String, Argument)*): String = {
      val answer = end(begin(tool, arguments*))
      assert(answer.isError, answer.text)
      answer.text
    }
  }

  private def withAgent(card: VulkanPhysicalDevice, text: String | Null = yard, patienceS: Double = 30, models: Path = newFolder())(body: Agent => Unit): Unit = {
    val file = newFolder().resolve("yard.jsonl")
    if (text != null) Files.writeString(file, text)
    editing(card, file, models) { hand =>
      hand.turn(3)
      hand.look(from = Pga3dPoint(-5, 7, -14), to = Pga3dPoint(0, 0.5, 0))
      body(new Agent(hand, patienceS))
    }
  }

  private def lineOf(name: String, x: Double): String = s"""{"thing":"$name","box":[1,1,1],"at":[$x,0,0]}"""

  cardTest("a house is built by the lines that the description of `change` has, as one step, and stands in the next picture; Ctrl+Z takes it back and `undo` brings it again, once it is told which") { card =>
    withAgent(card, text = null) { agent =>
      val lines = SceneTools.aboutChange.linesIterator.filter(_.startsWith("{")).toSeq
      // Claude Code cuts a description there
      assert(lines.size == 10 && SceneTools.aboutChange.length <= 4096)
      val opened = agent.layout
      assert(agent.ask("layout").contains("""{"thing":"slab","box":[40,0.2,40],"material":{"color":[0.4,0.4,0.4],"roughness":0.9},"at":[0,-0.2,0]}"""))
      val done = agent.ask("change", "step" -> "a house", "put" -> lines.mkString("\n"))
      assert(done.startsWith("Done, as the step \"agent: a house\"") && done.contains("9 new: crate-1, globe-1, house/roof-back"), done)
      assert(lines.forall(agent.layout.text.contains(_)) && agent.desk.hasChanges)
      assert(agent.hand.editor.status.text == "agent: a house; Ctrl+Z takes it back")

      agent.hand.aim(Pga3dPoint(0.3, 3.2, -1.2))
      assert(agent.ask("pick", "x" -> agent.hand.x.toInt, "y" -> agent.hand.y.toInt).startsWith("house/roof-front"))

      agent.hand.press(KeyChord.ctrl(GLFW_KEY_Z))
      assert(agent.layout eq opened)
      assert(agent.refusal("undo", "way" -> "again").contains("that step is \"agent: a house\""))
      assert(agent.ask("undo", "way" -> "again", "step" -> "agent: a house").contains("Done again"))
      assert(agent.layout.things.size == 10)
      assert(agent.ask("undo").contains("The scene is as it was opened") && (agent.layout eq opened))
      assert(agent.refusal("undo").contains("There is no step"))
    }
  }

  cardTest("a scene is told whole, by a part of a name, by a group and what is below it, and by a place; of a large one a part, and how to ask for the rest") { card =>
    withAgent(card) { agent =>
      val whole = agent.ask("layout")
      assert(whole.contains("3 things, saved.") && yard.linesIterator.drop(1).forall(whole.contains(_)) && whole.contains("Groups: yard (1), yard/far (1)"), whole)
      def named(arguments: (String, Argument)*): Set[String] = """"thing":"([^"]+)"""".r.findAllMatchIn(agent.ask("layout", arguments*)).map(_.group(1).nn).toSet

      assert(named("name" -> "FRO") == Set("front") && named("group" -> "yard") == Set("front", "back") && named("group" -> "yard/far") == Set("back") && named("group" -> "ya").isEmpty)
      assert(named("around" -> Seq(0, 0, -3), "within" -> 2.6) == Set("front", "slab") && named("around" -> Seq(0, 0, -3), "within" -> 2.4) == Set("slab"), "by the nearest side")
      assert(agent.ask("layout", "around" -> Seq(0, 0, -3), "within" -> 2.6).contains(s""""at":[0,0,0],"group":"yard"}\n  it reaches from [-0.5, 0, -0.5] to [0.5, 1, 0.5]"""))
      assert(named("around" -> Seq(100, 0, 0)).isEmpty && agent.refusal("layout", "within" -> 3).contains("with `around`"))

      agent.desk.scene.put((0 until 1000).foldLeft(agent.layout)((layout, i) => layout.withThing(LayoutThing(f"tree-$i%04d", at = Pga3dPoint(i, 0, 50)))), "a wood")
      val many = agent.ask("layout")
      assert(many.contains("**Of 1003 things the first 200 by name are below**") && many.contains("The last step: \"a wood\"") && many.linesIterator.count(_.startsWith("{\"thing\"")) == 200 && many.length < 20_000)
    }
  }

  cardTest("a mistake is told with its line and what to do, and nothing is changed: of a line, a name, a file that is not offered, and what is not read or was moved by the owner since") { card =>
    withAgent(card, models = TestCarFile.write(newFolder().resolve("car.gltf")).getParent.nn) { agent =>
      val opened = agent.layout
      def refused(put: String, away: String = ""): String = {
        val why = agent.refusal("change", "step" -> "a mistake", "put" -> put, "away" -> away)
        assert(why.startsWith("Nothing is changed") && (agent.layout eq opened) && agent.desk.scene.lastStep == null, why)
        why
      }

      assert(refused(s"${lineOf("a", 5)}\n{\"thing\":\"b\",\"box\":[1,1,1]}").contains("lines, line 2: "))
      assert(refused("""{"thing":"b","model":"tower","at":[0,0,0]}""").contains("put its line too"))
      assert(refused(lineOf("a", 5), away = "frnt").contains("no thing is called 'frnt'"))
      assert(refused("""{"model":"passwords","file":"../../secret.glb"}""").contains("of the owner's models"))
      assert(refused(lineOf("front", 5)).contains("""{"thing":"front","box":[1,1,1],"at":[0,0,0],"group":"yard"}"""))
      assert(refused("", away = "back").contains("1 of the lines"))
      assert(agent.refusal("change", "step" -> "nothing").contains("`put`, `away` or both") && agent.refusal("change", "put" -> lineOf("a", 5)).contains("it needs `step`"))

      agent.desk.scene.put(agent.layout.moved("front", Placement.at(0, 0, -1)), "move front")
      assert(agent.refusal("change", "step" -> "aside", "put" -> lineOf("front", 5)).contains("""[0,0,-1]"""))
      assert(agent.refusal("undo").contains("that step is \"move front\"") && agent.layout.thing("front").at.z == -1)
      agent.ask("change", "step" -> "aside", "put" -> lineOf("front", 5), "away" -> "back")
      assert(agent.layout.thing("front").at.x == 5 && !agent.layout.things.contains("back"))
      assert(agent.ask("change", "step" -> "aside", "put" -> lineOf("front", 5)).contains("no step"))
      assert(agent.ask("undo").contains("The last step is \"move front\""))
    }
  }

  cardTest("a model that the owner's folder has is put by its file, and told with its size; one that is broken is told") { card =>
    val models = newFolder()
    TestCarFile.write(models.resolve("car.gltf"))
    Files.writeString(models.resolve("broken.glb"), "no model")
    withAgent(card, models = models) { agent =>
      val told = agent.ask("layout").linesIterator.find(_.startsWith("Files")).get
      val files = told.substring(told.indexOf(": ") + 2).nn.split(", ")
      assert(files.length == 2 && files(1).endsWith("/car.gltf"), told)
      val lamps = """"lamps":[{"candela":60,"kelvin":2700}]"""
      assert(SceneTools.aboutChange.contains(s"`$lamps`"))
      val done = agent.ask("change", "step" -> "a car", "put" -> s"""{"model":"car","file":"${files(1)}",$lamps}\n{"thing":"car-1","model":"car","at":[3,0,0]}""")
      assert(!done.contains("cannot be read") && done.contains("1 models: car") && agent.desk.scene.standing.model("car") != null)
      assert(agent.ask("explain", "node" -> "car-1").contains("gives 60.0 cd: "))
      assert(agent.ask("layout", "name" -> "car").contains("The model 'car' reaches from ["))
      val broken = agent.ask("change", "step" -> "a wreck", "put" -> s"""{"model":"wreck","file":"${files(0)}"}\n{"thing":"wreck-1","model":"wreck","at":[-3,0,0]}""")
      assert(broken.contains("The model 'wreck' cannot be read"), broken)
    }
  }

  cardTest("while the owner drags, types or has a menu open a change waits: theirs goes on and is kept, and both are steps; if it takes long the agent is told, and nothing is changed") { card =>
    withAgent(card) { agent =>
      val hand = agent.hand
      agent.ask("layout")
      hand.click(Pga3dPoint(0, 0.5, -0.5))
      assert(agent.desk.chosen.names == ArraySeq("front"))
      hand.press(GLFW_KEY_G)
      hand.press(GLFW_KEY_X)
      val change = agent.begin("change", "step" -> "aside", "put" -> s"${lineOf("back", 7)}\n${lineOf("more", 9)}", "away" -> "")
      agent.turn(30)
      Thread.sleep(300)
      agent.turn(30)
      assert(!change.isDone && agent.desk.hands.isHeld && agent.desk.scene.lastStep == null)
      hand.press(GLFW_KEY_2)
      hand.press(GLFW_KEY_ENTER)
      assert(!agent.end(change).isError)
      assert(agent.layout.thing("front").at.x == 2 && agent.layout.thing("back").at.x == 7 && agent.layout.things.contains("more") && agent.desk.chosen.names == ArraySeq("front"))
      assert(agent.desk.scene.undo().nn.startsWith("agent: aside") && agent.desk.scene.undo().nn.startsWith("move front") && agent.desk.scene.lastStep == null)
    }
    withAgent(card, patienceS = 0.2) { agent =>
      agent.ask("layout")
      agent.hand.click(Pga3dPoint(0, 0.5, -0.5))
      agent.hand.press(GLFW_KEY_F2)
      val why = agent.refusal("change", "step" -> "away with it", "away" -> "front")
      assert(why.contains("the owner has a menu open") && agent.layout.things.contains("front"), why)
      agent.hand.choose("gate")
      assert(agent.layout.things.contains("gate") && agent.desk.scene.lastStep.nn == "name front gate")
      assert(agent.refusal("change", "step" -> "away with it", "away" -> "front").contains("no thing is called 'front'"))
    }
  }

  cardTest("a number that is typed in the panel is kept, and a change of the same thing that has waited for it is refused with the new line") { card =>
    withAgent(card) { agent =>
      val hand = agent.hand
      agent.ask("layout")
      hand.click(Pga3dPoint(0, 0.5, -0.5))
      hand.turn(2)
      def key(key: Int): Unit = for (isDown <- Seq(true, false)) hand.turnWith(ImGui.getIO.addKeyEvent(key, isDown))
      hand.turnWith(ImGui.setWindowFocus("editor/scene"))
      key(ImGuiKey.Tab)
      hand.turnWith(ImGui.getIO.addInputCharactersUTF8("4"))
      val change = agent.begin("change", "step" -> "aside", "put" -> lineOf("front", 9))
      Thread.sleep(300)
      agent.turn(30)
      assert(!change.isDone)
      key(ImGuiKey.Enter)
      val why = agent.end(change)
      assert(why.isError && why.text.contains("""{"thing":"front","box":[1,1,1],"at":[4,0,0],"group":"yard"}"""), why.text)
      assert(agent.layout.thing("front").at.x == 4 && agent.desk.scene.lastStep.nn == "x of front")
    }
  }

  cardTest("what the owner has chosen is told, an agent chooses too, and a click after it took a thing away finds what is there") { card =>
    withAgent(card) { agent =>
      assert(agent.ask("select") == "Nothing is chosen.")
      agent.hand.look(from = Pga3dPoint(0, 1.5, -10), to = Pga3dPoint(0, 0.5, 0))
      agent.hand.click(Pga3dPoint(0, 0.6, -0.5))
      val chosen = agent.ask("select")
      assert(chosen.contains("\"this one\"") && chosen.contains("""{"thing":"front","box":[1,1,1],"at":[0,0,0],"group":"yard"}""") && chosen.contains("from [-0.5, 0, -0.5] to [0.5, 1, 0.5]"), chosen)
      agent.hand.click()
      assert(agent.desk.chosen.names == ArraySeq("back"), "what is behind it")

      agent.ask("change", "step" -> "away with it", "away" -> "front")
      agent.hand.click()
      assert(agent.desk.chosen.names == ArraySeq("back"))
      assert(agent.ask("select", "names" -> "back\nslab").contains(", locked") && agent.desk.chosen.names == ArraySeq("back", "slab"))
      assert(agent.refusal("select", "names" -> "front").contains("no thing is called 'front'"))
      agent.ask("select", "names" -> "back")
      agent.hand.press(KeyChord.shift(GLFW_KEY_D))
      assert(agent.desk.isBusy && agent.ask("select").contains("{\"thing\":\"back-"), "a copy that is still at the mouse")
      agent.hand.press(GLFW_KEY_ESCAPE)
      assert(agent.ask("select", "names" -> "") == "Nothing is chosen." && agent.desk.chosen.isEmpty)
    }
  }

  cardTest("`save` writes the open file and none that another program has written since; the scene is seen from where its owner looks and from elsewhere") { card =>
    withAgent(card) { agent =>
      assert(agent.ask("save") == "All is in the file already.")
      agent.ask("change", "step" -> "one more", "put" -> lineOf("more", 4))
      assert(agent.ask("save") == "Saved: 4 things." && Files.readString(agent.desk.scene.file) == agent.layout.text && !agent.desk.hasChanges)
      agent.ask("change", "step" -> "another", "put" -> lineOf("another", 6))
      Files.writeString(agent.desk.scene.file, s"$yard${lineOf("by hand", 9)}\n")
      assert(agent.refusal("save").contains("The owner decides") && Files.readString(agent.desk.scene.file).nn.contains("by hand"))

      agent.hand.watch()
      val window = agent.end(agent.begin("picture"))
      assert((window.picture.getWidth, window.picture.getHeight) == (agent.hand.app.width, agent.hand.app.height))
      agent.hand.press(GLFW_KEY_KP_7)
      agent.hand.turn(60)
      assert(!agent.end(agent.begin("picture", "node" -> "back")).isError && !agent.end(agent.begin("picture", "stops" -> 1)).isError, "without perspective, from above")
    }
  }

  cardTest("`collect` makes a new folder beside that of the scene, of what is not saved too; a path and a folder that is there are refused, and it tells how the last one has ended") { card =>
    withAgent(card) { agent =>
      assert(agent.ask("collect") == "Nothing was collected yet.")
      agent.ask("layout")
      agent.ask("change", "step" -> "a box", "put" -> lineOf("box", 4))
      val folder = agent.layout.folder
      val name = s"${folder.getFileName} given"
      val told = agent.ask("collect", "folder" -> name)
      val there = folder.resolveSibling(name)
      assert(told.contains(s"in $there") && told == agent.ask("collect"))
      assert(Files.readString(there.resolve("yard.jsonl")) == agent.layout.text && agent.desk.hasChanges && !Files.readString(agent.desk.scene.file).nn.contains("box\",\"box"))
      assert(agent.refusal("collect", "folder" -> name).contains("is there already"))
      for (path <- Seq("../out", "/tmp/out", "a\\b", "..", ".git", " ", "c:out")) assert(agent.refusal("collect", "folder" -> path).contains("not a path"), path)

      agent.ask("change", "step" -> "another box", "put" -> lineOf("box-2", 8))
      agent.desk.scene.put(agent.layout.withModel(LayoutModel("gone", "gone.glb")), "a model that is not there")
      val why = agent.refusal("collect", "folder" -> s"$name 2")
      assert(why.contains("gone.glb, which the model 'gone' needs") && !Files.exists(folder.resolveSibling(s"$name 2")))
    }
  }

  cardTest("a model alone has the tools of the engine and none of a scene") { card =>
    editing(card) { hand =>
      hand.turn(3)
      val agent = new Agent(hand, patienceS = 30)
      for ((tool, arguments) <- Seq("layout" -> Seq.empty, "change" -> Seq("step" -> "a box", "put" -> lineOf("box", 0)), "select" -> Seq.empty, "save" -> Seq.empty, "collect" -> Seq("folder" -> "out"))) {
        assert(agent.refusal(tool, arguments*).contains("looks at the model car.gltf alone"))
      }
      hand.press(KeyChord.ctrl(GLFW_KEY_N))
      assert(agent.ask("layout").startsWith("a new scene: 1 thing"))
      agent.ask("change", "step" -> "a box", "put" -> lineOf("box", 0))
      assert(agent.refusal("save").contains("Ctrl+S") && agent.layout.things.contains("box"))
    }
  }

  cardTest("once the owner has opened another scene the door is as it was, and no change goes into the new scene before the agent is told of it; nor does one that waited for their hand") { card =>
    withAgent(card) { agent =>
      val hand = agent.hand
      val other = Files.writeString(newFolder().resolve("other.jsonl"), """{"layout":1}
        |{"thing":"front","box":[2,2,2],"at":[0,0,0]}
        |""".stripMargin)
      agent.ask("layout")
      hand.press(GLFW_KEY_F3)
      val waiting = agent.begin("change", "step" -> "a box", "put" -> lineOf("box", 5))
      agent.turn(30)
      assert(!waiting.isDone)
      hand.press(GLFW_KEY_ESCAPE)
      agent.end(waiting)
      hand.press(KeyChord.ctrl(GLFW_KEY_S))
      hand.press(GLFW_KEY_F3)
      val late = agent.begin("change", "step" -> "late", "put" -> lineOf("late", 7))
      agent.turn(30)
      hand.choose("new")
      hand.dropped = ArraySeq(other.toString)
      hand.turn(3)
      assert(hand.editor.desk.name == "other.jsonl")
      val told = agent.end(late)
      assert(told.isError && told.text.contains("other.jsonl") && agent.layout.things.size == 1, told.text)
      for ((tool, arguments) <- Seq("change" -> Seq("step" -> "none", "away" -> "front"), "undo" -> Seq.empty, "save" -> Seq.empty, "collect" -> Seq("folder" -> "out"))) assert(agent.refusal(tool, arguments*).contains("opened another scene"))
      assert(agent.ask("layout").startsWith("other.jsonl: 1 thing"))
      agent.ask("change", "step" -> "none", "away" -> "front")
      agent.ask("save")
      assert(Layout.read(other).things.isEmpty)
    }
  }
}

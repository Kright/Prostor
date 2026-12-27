package me.kright.prostor.editor

import imgui.ImGui
import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.remote.{McpAnswer, McpClient}
import me.kright.prostor.scenefile.{Layout, LayoutSky, LayoutThing}
import me.kright.prostor.sky.{EarthSky, Star}
import me.kright.prostor.vulkan.VulkanPhysicalDevice
import org.lwjgl.glfw.GLFW.*

import java.awt.image.BufferedImage
import java.net.{InetAddress, ServerSocket}
import java.nio.file.{Files, Path}
import java.util.concurrent.{CompletableFuture, TimeUnit}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Who knows no key: all by the mouse over the bar at the top */
class EditorBarSuite extends EditorTests {
  private val yard = """{"layout":1}
    |{"thing":"post","box":[1,1,1],"at":[0,0,0]}
    |{"thing":"slab","box":[40,0.2,40],"at":[0,-0.2,0]}
    |""".stripMargin

  private def fileOfYard(): Path = Files.writeString(newFolder().resolve("yard.jsonl"), yard)

  private def withYard(card: VulkanPhysicalDevice, file: Path = fileOfYard(), port: Int = 0, width: Int = 960)(body: (EditorHand, BarHand, SceneDesk) => Unit): Unit =
    Using.resource(new EditorHand(sameAs(card), EditorOptions(file, newFolder(), isLaptop = false), width = width, port = port)) { hand =>
      hand.turn(3)
      hand.look(from = Pga3dPoint(-5, 7, -14), to = Pga3dPoint(0, 0.5, 0))
      body(hand, new BarHand(hand), hand.editor.desk.asInstanceOf[SceneDesk])
    }

  private def assertAllAreSeen(hand: EditorHand): Unit = {
    val bar = new BarHand(hand)
    for ((menu, parts) <- hand.editor.keys.parts.groupBy(_.menu)) {
      val submenus = parts.map(_.name).filter(_.nonEmpty).distinct
      val seen = bar.linesOf(menu.toString) ++ submenus.flatMap(name => bar.linesOf(menu.toString, name))
      val commands = parts.flatMap(_.rows).collect { case command: EditorCommand => command.name }
      assert(commands.forall(seen.contains), s"$menu: ${commands.filterNot(seen.contains)}")
    }
  }

  cardTest("every command is a line of a menu, with a scene and with a model") { card =>
    // narrower a list would lie over its menu
    withYard(card, width = 1280)((hand, _, _) => assertAllAreSeen(hand))
    Using.resource(new EditorHand(sameAs(card), EditorOptions(carFile(), newFolder(), isLaptop = false), width = 1280)) { hand =>
      hand.turn(3)
      assertAllAreSeen(hand)
    }
  }

  cardTest("a box is added, moved, given back, moved again and saved; nothing jumps at first, and the click on the line ends no motion") { card =>
    val file = fileOfYard()
    withYard(card, file) { (hand, bar, desk) =>
      bar.click("Add", "box")
      assert(desk.isBusy)
      hand.aim(Pga3dPoint(-3, 0, 2))
      hand.turn(3)
      hand.click()
      val box = desk.chosen.active.nn
      def place: Pga3dPoint = desk.scene.standing.layout.thing(box).at
      val put = desk.scene.layout.thing(box).at
      assert((put - Pga3dPoint(-3, 0, 2)).norm < 0.1)

      bar.click("Object", "Move")
      assert(desk.isBusy && (place - put).norm < 1e-9 && hand.editor.status.text.contains("a click keeps it") && hand.app.input.capturesMouse)
      bar.move(hand.x + 60, hand.y)
      assert((place - put).norm > 0.3)
      hand.click(GLFW_MOUSE_BUTTON_RIGHT)
      assert(!desk.isBusy && (place - put).norm < 1e-9 && !hand.app.input.capturesMouse)

      bar.click("Object", "Move")
      bar.move(hand.x + 60, hand.y)
      hand.click()
      val moved = desk.scene.layout.thing(box).at
      assert(!desk.isBusy && (moved - put).norm > 0.3)
      for (line <- Seq("Rotate", "Scale")) {
        bar.click("Object", line)
        assert(desk.isBusy && desk.scene.standing.layout.thing(box) == desk.scene.layout.thing(box), line)
        hand.press(GLFW_KEY_ESCAPE)
      }
      bar.click("Object", "Duplicate and move")
      bar.move(hand.x + 60, hand.y)
      assert(desk.isBusy && hand.editor.status.text.contains("leaves the copy"))
      hand.click()
      val copy = desk.chosen.active.nn
      assert(!desk.isBusy && copy != box && (place - moved).norm < 1e-9 && (desk.scene.layout.thing(copy).at - moved).norm > 0.3)

      bar.click("File", "Save")
      assert(!desk.hasChanges && Layout.read(file).thing(box).at == moved)
    }
  }

  cardTest("what cannot be done is grey: a click on it does nothing and it says why; while a menu is open no key and no click comes to the scene, and a change from outside waits") { card =>
    withYard(card) { (hand, bar, desk) =>
      val before = desk.scene.layout
      bar.click("Object", "Delete")
      assert(hand.editor.bar.isOpen && desk.scene.layout.things == before.things)
      assert(hand.editor.inHand.nn == "has a menu open")
      hand.press(GLFW_KEY_N)
      hand.aim(Pga3dPoint(0, 0.5, 0))
      hand.click()
      assert(desk.panel.isOpen && desk.chosen.isEmpty)
      hand.press(GLFW_KEY_ESCAPE)
      hand.turn(2)
      assert(!hand.editor.bar.isOpen && hand.editor.inHand == null)
      hand.click(Pga3dPoint(0, 0.5, 0))
      bar.click("Object", "Delete")
      assert(!hand.editor.bar.isOpen && !desk.scene.layout.things.contains("post"))
      bar.click("Edit", "Undo")
      assert(desk.scene.layout.things == before.things)
    }
  }

  cardTest("the hour is dragged in the menu and is seen meanwhile; the whole drag is one step of undo") { card =>
    withYard(card) { (hand, bar, desk) =>
      bar.goTo("Sky", "An hour later")
      bar.move(hand.x + 60, 40)
      val seen = ArraySeq.newBuilder[Double]
      bar.drag(right = 20) {
        for (_ <- 0 until 5) {
          seen += EditedScene.skyOf(desk.scene.standing.layout).hour
          bar.move(hand.x + 10, hand.y)
        }
        assert(desk.scene.lastStep == null)
      }
      assert(seen.result().distinct.size == 5 && desk.scene.lastStep.nn == "the hour of the sky")
      val sky = desk.scene.layout.sky.nn
      assert(sky.hour > seen.result().last && sky.day == 172)
      hand.press(GLFW_KEY_ESCAPE)
      bar.click("Edit", "Undo")
      assert(desk.scene.layout.sky == null && desk.scene.lastStep == null)
    }
  }

  cardTest("a number that is typed for the sky is a step though the menu is shut by a click beside it") { card =>
    withYard(card) { (hand, bar, desk) =>
      bar.goTo("Sky", "An hour later")
      bar.move(hand.x + 60, 65)
      hand.turnWith(ImGui.getIO.addKeyEvent(imgui.flag.ImGuiKey.ImGuiMod_Ctrl, true))
      bar.press()
      hand.turnWith(ImGui.getIO.addKeyEvent(imgui.flag.ImGuiKey.ImGuiMod_Ctrl, false))
      hand.turnWith(ImGui.getIO.addInputCharactersUTF8("355"))
      hand.turn(2)
      bar.move(500, 400)
      bar.press()
      assert(!hand.editor.bar.isOpen && desk.scene.layout.sky.nn.day == 355 && desk.scene.lastStep.nn == "the day of the sky")
      bar.click("Edit", "Undo")
      assert(desk.scene.layout.sky == null)
    }
  }

  cardTest("the door for an agent is opened by a tick, answers, is shut while one waits, and opens again; its command goes to the clipboard") { card =>
    withYard(card) { (hand, bar, _) =>
      val door = hand.editor.door
      assert(!door.isOpen && door.command == null)
      for (_ <- 0 until 3) {
        bar.click("Edit", "Remote, a door for an agent")
        assert(door.isOpen && hand.editor.doorWindow.isOpen)
        val command = door.command.nn
        val address = command.split(' ').last
        val asked = beside(new McpClient(address, "2026-07-28").call("layout"))
        while (!asked.isDone) hand.turn()
        assert(asked.get(1, TimeUnit.SECONDS).text.contains("\"post\""))

        val besideCopy = ImGui.getMainViewport.getWorkCenterX + 19.5 * ImGui.getFontSize
        for (y <- 100 until 300 by 12 if !command.equals(ImGui.getClipboardText)) {
          bar.move(besideCopy, y)
          bar.press()
        }
        assert(command.equals(ImGui.getClipboardText))
        ImGui.setClipboardText("")

        bar.goTo("Edit", "Remote, a door for an agent")
        val waiting = beside(new McpClient(address, "2025-06-18").call("change", """{"step":"none","away":"post"}"""))
        for (_ <- 0 until 20) {
          hand.turn()
          Thread.sleep(10)
        }
        assert(!waiting.isDone)
        bar.press()
        val told = waiting.get(5, TimeUnit.SECONDS)
        assert(!door.isOpen && told.isError && told.text.startsWith("The door is shut"), told.text)
      }
    }
  }

  cardTest("a port that another program has is told in the line at the bottom, and the tick stays off until the port is free") { card =>
    Using.resource(new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) { other =>
      withYard(card, port = other.getLocalPort) { (hand, bar, _) =>
        bar.click("Edit", "Remote, a door for an agent")
        assert(!hand.editor.door.isOpen && !hand.editor.doorWindow.isOpen && hand.editor.status.text.contains(s"${other.getLocalPort} is taken"))
        other.close()
        bar.click("Edit", "Remote, a door for an agent")
        assert(hand.editor.door.isOpen)
      }
    }
  }

  cardTest("at night there are stars, and without them the picture is another; to another hour the eye is used at once") { card =>
    withYard(card) { (hand, _, desk) =>
      hand.watch()
      val sky = hand.app.environment.asInstanceOf[EarthSky]
      while (sky.stars.length == 0) hand.turn()
      desk.panel.isOpen = false
      desk.scene.put(desk.scene.layout.withSky(LayoutSky(latitude = 0.97, day = 355, hour = 0)), "a night")
      hand.look(from = Pga3dPoint(0, 2, 0), to = Pga3dPoint(0, 3, -1))
      hand.turn(30)
      val withStars = hand.shown
      val known = sky.stars
      sky.stars = FlatArray.empty[Star]
      hand.turn(30)
      val without = hand.shown
      sky.stars = known
      assert(brighter(withStars, without) > 50)
    }
  }

  private def brighter(a: BufferedImage, b: BufferedImage): Int =
    (for (x <- 0 until a.getWidth; y <- 0 until a.getHeight) yield (a.getRGB(x, y) >> 8 & 255) - (b.getRGB(x, y) >> 8 & 255)).count(_ > 12)

  private def beside(body: => McpAnswer): CompletableFuture[McpAnswer] =
    CompletableFuture.supplyAsync(() => body, task => { val _ = Thread.ofVirtual().nn.start(task) }).nn
}

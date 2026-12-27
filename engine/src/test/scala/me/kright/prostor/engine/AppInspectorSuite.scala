package me.kright.prostor.engine

import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.view.{Displays, Exposure}
import me.kright.prostor.vulkan.*
import org.lwjgl.glfw.GLFW.{GLFW_KEY_F1, GLFW_KEY_F12, GLFW_KEY_F2}

import java.io.ByteArrayOutputStream
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.Using

class AppInspectorSuite extends ProstorAppTests {
  private val sunny = Exposure.ofEv100(15)

  /** a turn whose picture is light of one brightness everywhere, or of two, one after another */
  private def turn(app: ProstorApp, nits: Double*)(between: VulkanCommandList => Unit = _ => ()): Unit = {
    assert(app.nextFrame())
    app.draw(app.look(Pga3dMotor.id, Displays.row(app.windows.length, width = 0.6, height = 0.34, distance = 0.7))) { list =>
      for ((light, i) <- nits.zipWithIndex) {
        if (i > 0) between(list)
        val texel = (light * app.picture.scale).toFloat
        list.render(new VulkanRenderPass("test/light", ArraySeq(VulkanAttachment(app.picture.color.whole, VulkanLoad.Clear(texel, texel, texel, 1f)))))(_ => ())
      }
    }
  }

  /** the light that the panel of an image shows, as a part of its range */
  private def share(app: ProstorApp): Double = {
    val image = app.device.lifetimes.live.collectFirst { case found: VulkanImage if found.label == "inspector/image" => found }.get
    val shown = VulkanTestPixels.of(image.whole)(using app.device).rgba(20, 20).head / 255.0
    SrgbCurve.toLinear(shown)
  }

  private def inspected(card: VulkanPhysicalDevice): ProstorApp =
    new ProstorApp("test", 640, 360, new HeadlessRun(frames = 100), inspector = true, validation = VulkanValidation.Core, card = sameAs(card), cache = null)

  cardTest("the image under F1 is the picture in cd/m2 up to the white of its exposure, of another size too, and any image between two passes") { card =>
    Using.resource(inspected(card)) { app =>
      val inspector = app.inspecting.nn
      inspector.showsPanels = true
      turn(app, 10000)()
      assert(Math.abs(share(app) - 10000 * sunny) < 0.01)

      app.addWindow(200, 360)
      turn(app, 20000)()
      assert(app.picture.width == 840 && Math.abs(share(app) - 20000 * sunny) < 0.01)

      inspector.image.choose(app.picture.color.label)
      turn(app, 5000, 30000)(inspector.record(_))
      assert(Math.abs(share(app) - 5000 * sunny) < 0.01)
      turn(app, 5000, 30000)()
      assert(Math.abs(share(app) - 30000 * sunny) < 0.01)
    }
  }

  cardTest("the panels of F1 and F2 stay open while settings change: the image is that of the new picture") { card =>
    Using.resource(inspected(card)) { app =>
      val inspector = app.inspecting.nn
      inspector.showsPanels = true
      inspector.showsGraph = true
      val packed = VulkanFormat.B10G11R11Float
      val start = app.settings
      for ((settings, i) <- Seq(start, start.copy(samples = 1), start.copy(color = packed), start.copy(samples = 1, color = packed, scale = 0.5), start).zipWithIndex) {
        app.settings = settings
        val nits = 5000.0 * (i + 1)
        for (_ <- 0 until 4) turn(app, nits)()
        assert(app.drawnSettings == settings && Math.abs(share(app) - nits * sunny) < 0.02, s"$settings: ${share(app)}, not ${nits * sunny}")
      }
    }
  }

  cardTest("while the panels are closed a frame has no pass of theirs") { card =>
    Using.resource(inspected(card)) { app =>
      val inspector = app.inspecting.nn
      for (shows <- Seq(false, true, false)) {
        inspector.showsPanels = shows
        for (_ <- 0 until 3) turn(app, 1000)()
        assert(app.report.contains("inspector/image") == shows, app.report)
      }
    }
  }

  cardTest("a panel is opened alone, one that the app has nothing for not at all; the pointer is free while any is open; F1 closes what is open, and opens all") { card =>
    val run = pressing(GLFW_KEY_F1, 4, 6)
    Using.resource(new ProstorApp("test", 640, 360, run, inspector = true, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      val inspector = app.inspecting.nn
      def shown: Set[AppPanel] = AppPanel.values.filter(inspector.shows).toSet
      turn(app, 1000)()
      assert(shown.isEmpty && !app.input.needsPointer)
      inspector.show(AppPanel.Memory)
      inspector.show(AppPanel.Sky)
      turn(app, 1000)()
      assert(shown == Set(AppPanel.Memory) && app.input.needsPointer)
      turn(app, 1000)()
      turn(app, 1000)()
      assert(shown.isEmpty)
      turn(app, 1000)()
      assert(!app.input.needsPointer)
      turn(app, 1000)()
      assert(shown == Set(AppPanel.Times, AppPanel.Settings, AppPanel.Memory, AppPanel.Image))
    }
  }

  /** the frames in which a key goes down, and up in the next */
  private def pressing(key: Int, frames: Long*): HeadlessRun =
    new HeadlessRun(frames = 100, script = (number, input) => input.keys.set(key, isDown = frames.contains(number)))

  cardTest("F2 opens the graph of the frame, with the passes of the program and light in the range of the picture, and closes it") { card =>
    val run = pressing(GLFW_KEY_F2, 2, 60)
    Using.resource(new ProstorApp("test", 640, 360, run, inspector = true, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      val inspector = app.inspecting.nn
      turn(app, 1000)()
      assert(!inspector.showsGraph && app.device.queue.observer == null)
      app.exposure = sunny * 100
      for (_ <- 2 until 60) turn(app, 1000)()
      assert(inspector.showsGraph && inspector.graph.graph.passAt("test/light") != null)
      assert(Math.abs(inspector.graph.viewer.luminanceRange.to * sunny * 100 - 1) < 1e-3)
      assert(told(app, "test/light").contains("Draws main/color after test/light"))
      turn(app, 1000)()
      assert(!inspector.showsGraph)
      Thread.sleep(1100)
      for (_ <- 0 until 3) turn(app, 1000)()
      assert(app.device.queue.observer == null && !app.report.contains("inspector/"))
    }
  }

  cardTest("F12 saves the frame and prints its times, then the graph of the next one, and leaves nobody at the queue") { card =>
    val printed = new ByteArrayOutputStream
    val folder = Files.createTempDirectory(Files.createDirectories(Path.of("target")), "pictures")
    val run = pressing(GLFW_KEY_F12, 3)
    Using.resource(new ProstorApp("test", 640, 360, run, panels = true, validation = VulkanValidation.Core, card = sameAs(card), cache = null)) { app =>
      Using.resource(new AppInspector(app, folder)) { inspector =>
        Console.withOut(printed) {
          for (_ <- 0 until 10) {
            assert(app.nextFrame())
            inspector.draw()
            app.draw(app.look(Pga3dMotor.id)) { list =>
              list.render(new VulkanRenderPass("test/light", ArraySeq(VulkanAttachment(app.picture.color.whole, VulkanLoad.Clear(1f, 1f, 1f, 1f)))))(_ => ())
            }
          }
        }
        assert(app.device.queue.observer == null)
      }
    }
    val text = printed.toString
    assert(Files.exists(folder.resolve("test-frame-0002.png")) && text.contains("frame-0002.png"))
    assert(text.contains("test/light: nothing -> main/color") && text.split("what it reads -> what it leaves", -1).length == 2, text)
  }

  private def told(app: ProstorApp, pass: String): String =
    app.inspecting.nn.graph.graph.passAt(pass).nn.writes.map(use => s"${use.use} ${use.state.name}").mkString(", ")
}

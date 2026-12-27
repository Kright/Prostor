package me.kright.prostor.inspector

import imgui.ImGui
import imgui.callback.ImStrConsumer
import me.kright.prostor.imgui.{ImGuiTestPicture, ImGuiTestScreen}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class FrameTimesSuite extends VulkanDeviceSuite {
  test("a plot is as high as the next of 1, 2, 5, 10…") {
    for ((highest, scale) <- Seq(0f -> 0.1f, 0.15f -> 0.2f, 0.9f -> 1f, 1.01f -> 2f, 4.9f -> 5f, 6.94f -> 10f, 16.7f -> 20f, 20.5f -> 50f, 900f -> 1000f)) {
      assert(Math.abs(FramePlot.scaleFor(highest) / scale - 1f) < 1e-5f, highest)
    }
  }

  for (scale <- Seq(1.0, 1.5)) deviceTest(s"the panel shows the tree of a mean frame, its bytes and its times, at scale $scale") {
    withScope { scope =>
      val screen = scope(new ImGuiTestScreen((460 * scale).toInt, (400 * scale).toInt, scale))
      val (from, to) = (scope(ImGuiTestPicture.gradient(VulkanFormat.Rgba8)), scope(ImGuiTestPicture.gradient(VulkanFormat.Rgba8)))
      val frames = scope(new VulkanFrames)
      val times = new FrameTimes(frames.history)
      var shown = ""
      screen.panels.io.setSetClipboardTextFn(new ImStrConsumer { override def accept(text: String): Unit = shown = text })

      def frame(isLogged: Boolean, isFirst: Boolean = false): Unit = {
        frames.await()
        device.uploads.writeImage(from)(_.fill(1))
        screen.frame {
          ImGui.setNextWindowPos(10f, 10f)
          ImGui.setNextWindowSize((440 * scale).toFloat, (380 * scale).toFloat)
          ImGui.begin("Кадр")
          if (isLogged) ImGui.logToClipboard()
          times.draw()
          if (isLogged) ImGui.logFinish()
          ImGui.end()
        }
        frames.frame { list =>
          list.scope("world") {
            list.scope("near")(list.copy(from.whole, to.whole))
            list.scope("far")(list.copy(from.whole, to.whole))
          }
          if (isFirst) list.scope("once")(())
          screen.record(list)
        }
      }
      frame(isLogged = true)
      assert(shown.contains("a mean frame") && times.rows.isEmpty)

      frame(isLogged = false, isFirst = true)
      for (_ <- 0 until 20) frame(isLogged = false)
      val early = times.rows
      assert(early.nonEmpty)
      Thread.sleep(510)
      for (_ <- 0 until 20) frame(isLogged = false)
      assert(times.rows ne early)
      val stay = times.rows
      frame(isLogged = false)
      assert(times.rows eq stay)
      Thread.sleep(510)
      frame(isLogged = true)
      VulkanTestPixels.of(screen.picture.whole).save(s"times-$scale")

      def row(label: String): FrameTimesRow = times.rows.find(_.label == label).get
      assert(times.rows.map(_.label).toSet == Set("uploads", "world", "once", "cleared", "panels"))
      // more than the image of each frame: letters that were new
      assert(row("uploads").cpu == "-" && row("uploads").copied.stripSuffix(" kB").toDouble >= 131.1)
      assert(row("once") == FrameTimesRow("once", cpu = "", gpu = "", copied = "", inside = ArraySeq.empty))
      val world = row("world")
      assert(world.inside.map(_.label) == Seq("near", "far") && world.inside.forall(_.copied == "131.1 kB") && world.copied == "262.1 kB")
      assert(world.cpu.toDouble > 0 && world.gpu.toDouble > 0 && world.gpu.toDouble >= world.inside(0).gpu.toDouble)
      for (text <- Seq("fps", "waiting", "CPU", "copied", "world", "far", "262.1 kB", world.gpu)) assert(shown.contains(text), s"in $shown")
    }
  }
}

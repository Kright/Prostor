package me.kright.prostor.inspector

import imgui.ImGui
import me.kright.prostor.imgui.ImGuiTestScreen
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.ThreadAllocations

/** What the graph of 20 passes a display costs a frame, open and closed again, against a frame without the panel. An image has a third of the
 * width and of the height.
 * {{{inspector/Test/runMain me.kright.prostor.inspector.FrameGraphBenchmark 2560 1440 3}}} */
object FrameGraphBenchmark {
  private inline val frameCount = 4000

  def main(args: Array[String]): Unit = {
    val (width, height, displays) = (args(0).toInt, args(1).toInt, args(2).toInt)
    withScope { scope =>
      val instance = scope(new VulkanInstance("graph", VulkanValidation.Off))
      given device: VulkanDevice = scope(new VulkanDevice(instance))
      println(s"$device, $width x $height, $displays displays")
      val screen = scope(new ImGuiTestScreen(width, height))
      val frames = scope(new VulkanFrames)
      val busy = scope(new GraphBusyFrame(width / 3, height / 3))
      val panel = scope(new FrameGraphPanel(screen.glsl, frames.history))

      def measure(name: String, isOpen: Boolean): Unit = {
        val (panelNs, recordNs, gpuNs, bytes) = (new Array[Long](frameCount), new Array[Long](frameCount), new Array[Long](frameCount), new Array[Long](frameCount))
        for (i <- 0 until frameCount) {
          frames.await()
          val completed = frames.history.completed
          if (completed != null) gpuNs(i) = completed.gpuNs
          bytes(i) = ThreadAllocations.during {
            val begun = System.nanoTime()
            screen.frame {
              ImGui.setNextWindowPos(0f, 0f)
              ImGui.setNextWindowSize(width.toFloat, height.toFloat)
              if (isOpen) {
                ImGui.begin("graph")
                panel.draw()
                ImGui.end()
              }
            }
            panelNs(i) = System.nanoTime() - begun
          }
          val begun = System.nanoTime()
          frames.frame { list =>
            busy.record(list, displays)
            screen.record(list)
          }
          recordNs(i) = System.nanoTime() - begun
        }

        def us(values: Array[Long], part: Double): Double = values.drop(frameCount / 2).sorted.apply((frameCount / 2 * part).toInt) * 1e-3
        println(f"$name%-8s µs: panel ${us(panelNs, 0.5)}%6.1f, 99%% ${us(panelNs, 0.99)}%7.1f; record ${us(recordNs, 0.5)}%6.1f, 99%% ${us(recordNs, 0.99)}%7.1f; " +
          f"GPU of the frame ${us(gpuNs, 0.5)}%7.1f; ${us(bytes, 0.5)}%.1f kB")
      }

      for (_ <- 0 until 3) {
        measure("closed", isOpen = false)
        measure("folded", isOpen = true)
        panel.unfoldAll()
        measure("open", isOpen = true)
        panel.foldAll()
        Thread.sleep(1100)
      }
    }
  }
}

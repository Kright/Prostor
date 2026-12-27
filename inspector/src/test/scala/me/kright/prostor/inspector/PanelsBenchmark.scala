package me.kright.prostor.inspector

import imgui.ImGui
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.imgui.{ImGuiTestPicture, ImGuiTestScreen, ImGuiTexture}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.ThreadAllocations

import scala.collection.immutable.ArraySeq

/** What panels cost the CPU and the GPU: the times of a frame of 60 rows, the memory of 50 000 resources, an image as large as
 * the screen; 30 sliders, 40 lines of text and a picture.
 * {{{inspector/Test/runMain me.kright.prostor.inspector.PanelsBenchmark 2560 1440}}} */
object PanelsBenchmark {
  private inline val frameCount = 10000

  def main(args: Array[String]): Unit = {
    val (width, height) = (args(0).toInt, args(1).toInt)
    withScope { scope =>
      val instance = scope(new VulkanInstance("panels", VulkanValidation.Off))
      given device: VulkanDevice = scope(new VulkanDevice(instance))
      println(s"$device, $width x $height")
      def run(name: String, openPath: String = "", imageLabel: String = "")(panelsOf: PanelsBenchmark => Unit): Unit = withScope { inner =>
        val benchmark = inner(new PanelsBenchmark(width, height))
        benchmark.memory.open(openPath)
        benchmark.image.choose(imageLabel)
        measure(name, benchmark, () => panelsOf(benchmark))
      }
      run("no panels")(_ => ())
      run("the times")(_.drawTimes())
      run("the usual set") { panels =>
        panels.drawTimes()
        panels.drawOthers()
      }
      withScope { inner =>
        for (samples <- Seq(1, 4)) {
          val image = inner(new VulkanImage(VulkanImageInfo(s"test/of_$samples", VulkanFormat.Rgba16Float, width, height, samples = samples, target = true)))
          val pass = new VulkanRenderPass("test/filled", ArraySeq(VulkanAttachment(image.whole, VulkanLoad.Clear(0.1f, 0.2f, 0.3f, 1f))))
          device.queue.run("test/filled")(_.render(pass)(_ => ()))
          run(s"image, $samples", imageLabel = image.label)(_.drawImage())
        }
        run("all of F1", imageLabel = "test/of_1") { panels =>
          panels.drawTimes()
          panels.drawMemory()
          panels.drawImage()
        }
      }
      withScope { inner =>
        for (i <- 0 until 50000) inner(new VulkanBuffer[Int](s"models/house${i / 10}/part${i % 10}", 1 + i % 100))
        run("memory, closed")(_.drawMemory())
        run("memory, open", openPath = "models")(_.drawMemory())
        run("it changes", openPath = "models") { panels =>
          new VulkanBuffer[Int]("models/one", 1).close()
          panels.drawMemory()
        }
      }
    }
  }

  private def measure(name: String, benchmark: PanelsBenchmark, drawPanels: () => Unit): Unit = {
    import benchmark.{frames, screen}
    val passes = Array.tabulate(20)(i => s"pass $i")
    val (panelsNs, drawNs, gpuNs, bytes) = (new Array[Long](frameCount), new Array[Long](frameCount), new Array[Long](frameCount), new Array[Long](frameCount))

    for (i <- 0 until frameCount) {
      frames.await()
      val completed = frames.history.completed
      if (completed != null) gpuNs(i) = gpuOfPanels(completed.record)

      bytes(i) = ThreadAllocations.during {
        val begun = System.nanoTime()
        screen.frame(drawPanels())
        panelsNs(i) = System.nanoTime() - begun
      }
      frames.frame { list =>
        list.scope("world") {
          for (pass <- passes) list.scope(pass)(list.scope("one")(list.scope("two")(())))
        }
        list.render(screen.cleared)(_ => ())
        val begun = System.nanoTime()
        benchmark.image.record(list)
        list.render(screen.over)(render => screen.panels.draw(list, render))
        drawNs(i) = System.nanoTime() - begun
      }
    }
    // only then strings are made
    val refreshed = (0 until frameCount).filter(bytes(_) > 5000)
    val data = ImGui.getDrawData
    val commands = (0 until data.getCmdListsCount).map(data.getCmdListCmdBufferSize).sum
    println(f"$name%-15s µs, CPU: panels ${us(panelsNs, 0.5)}%6.1f, 99%% ${us(panelsNs, 0.99)}%6.1f, " +
      refreshedText(refreshed.map(panelsNs(_) / 1000)) +
      f"draw ${us(drawNs, 0.5)}%6.1f; GPU ${us(gpuNs, 0.5)}%6.1f; " +
      f"${at(bytes, 0.5)} bytes; ${data.getTotalVtxCount} vertices, ${data.getTotalIdxCount} indices, $commands draws")
  }

  /** of all after the picture */
  private def gpuOfPanels(record: VulkanRecord): Long = {
    var row = record.rowCount - 1
    var sum = 0L
    while (record.labelOf(row) != "cleared") {
      sum += record.gpuNsOf(row)
      row -= 1
    }
    sum
  }

  private def refreshedText(us: Seq[Long]): String =
    if (us.isEmpty) "" else s"${us.length} with new strings, ${us(us.length / 2)} and at most ${us.max}, the last ${us.takeRight(8).mkString(" ")}; "

  /** of the second half, warm */
  private def at(values: Array[Long], part: Double): Long = values.drop(frameCount / 2).sorted.apply((frameCount / 2 * part).toInt)

  private def us(ns: Array[Long], part: Double): Double = at(ns, part) * 1e-3
}


final class PanelsBenchmark(width: Int, height: Int)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val screen: ImGuiTestScreen = scope(new ImGuiTestScreen(width, height))
  val frames: VulkanFrames = scope(new VulkanFrames)
  val times: FrameTimes = new FrameTimes(frames.history)
  val memory: DeviceMemory = new DeviceMemory
  val image: FrameImage = scope(new FrameImage(screen.glsl))
  private val picture = scope(ImGuiTestPicture.gradient(VulkanFormat.Rgba8))
  private val values = Array.fill(30)(Array(0.5f))
  private val labels = Array.tabulate(30)(i => s"value $i")
  private val lines = Array.tabulate(40)(i => s"line $i of a log with a dozen words about what has happened in the world")

  def drawTimes(): Unit = window("times", x = 10f, wide = 400f)(times.draw())

  def drawMemory(): Unit = window("memory", x = 420f, wide = 500f)(memory.draw())

  def drawImage(): Unit = window("image", x = 930f, wide = 600f)(image.draw())

  def drawOthers(): Unit = {
    window("values", x = 420f, wide = 300f) {
      var i = 0
      while (i < values.length) {
        ImGui.sliderFloat(labels(i), values(i), 0f, 1f)
        i += 1
      }
    }
    window("log", x = 730f, wide = 530f) {
      ImGui.image(ImGuiTexture.of(picture.whole), 512f, 256f)
      var i = 0
      while (i < lines.length) {
        ImGui.textUnformatted(lines(i))
        i += 1
      }
    }
  }

  private inline def window(name: String, x: Float, wide: Float)(inline body: Unit): Unit = {
    ImGui.setNextWindowPos(x, 10f)
    ImGui.setNextWindowSize(wide, height - 20f)
    ImGui.begin(name)
    body
    ImGui.end()
  }

  override def close(): Unit = scope.close()
}

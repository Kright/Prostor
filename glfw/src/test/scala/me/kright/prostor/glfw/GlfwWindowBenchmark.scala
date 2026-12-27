package me.kright.prostor.glfw

import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** What a frame shown in windows waits for, and how far the CPU runs ahead of the display. Windows of 256×256 are on the desktop for some
 * seconds and do not take the keyboard. Without validation. */
object GlfwWindowBenchmark {
  private val size = 256

  /** @param args `hidden` for windows that are not on the desktop */
  def main(args: Array[String]): Unit = withScope { scope =>
    val glfw = scope(new Glfw)
    val instance = scope(new VulkanInstance("windows", VulkanValidation.Off, glfw.surfaceExtensions))
    glfw.monitors.foreach(println)
    println("ms, medians and the worst of a hundred frames; input: from the poll to the return of the present")
    println("%-10s %-8s %16s %16s %16s %16s %8s".format("windows", "vsync", "period", "acquire", "cpu", "input", "shown"))
    for (card <- instance.devices) withScope { scope =>
      println(card)
      given device: VulkanDevice = scope(new VulkanDevice(instance, VulkanNeeds(Set(VulkanFeature.Swapchain)), card))
      val frames = scope(new VulkanFrames)
      val picture = scope(new VulkanImage(VulkanImageInfo("bench/picture", VulkanFormat.Rgba8, size, size)))
      VulkanTestPictures.upload(picture.whole, VulkanTestPictures.noise(picture.whole, seed = 1))
      val surfaces = ArraySeq.tabulate(3) { i =>
        scope(new VulkanWindowSurface(s"bench/window $i", scope(new GlfwTestWindow(glfw, size, size, isVisible = !args.contains("hidden")))))
      }

      for (vsync <- Seq(true, false); count <- 1 to surfaces.length) {
        val shown = surfaces.take(count)
        val measured = measure(frame(glfw, frames, picture, shown, vsync))
        println("%-10d %-8s %16s %16s %16s %16s %8.2f".format(count, vsync,
          text(measured.map(_.begunNs).sliding(2).map(two => two(1) - two(0)).to(ArraySeq)),
          text(measured.map(_.acquireNs)),
          text(measured.map(_.cpuNs)),
          text(measured.map(_.inputNs)),
          measured.map(_.shown).sum.toDouble / measured.length / count))
      }

      // nothing is in the queue of the display after a pause: the frames before the first long wait are those the CPU is ahead
      val bursts = Seq.fill(3) {
        Thread.sleep(300)
        ArraySeq.fill(6)(frame(glfw, frames, picture, surfaces.take(1), vsync = true)).map(measured => f"${measured.acquireNs / 1e6}%.1f").mkString(" ")
      }
      println(s"acquire after a pause: ${bursts.mkString("; ")}")
    }
  }

  /** a hundred after twenty, or what comes in three seconds: a monitor that sleeps takes one a second */
  private def measure(frame: => GlfwMeasuredFrame): ArraySeq[GlfwMeasuredFrame] = {
    val until = System.nanoTime() + 3_000_000_000L
    val measured = ArrayBuffer[GlfwMeasuredFrame]()
    while (measured.length < 120 && (measured.length < 3 || System.nanoTime() < until)) measured += frame
    measured.drop(Math.min(20, measured.length - 3)).to(ArraySeq)
  }

  /** the first of the windows is the main one, others do not hold it */
  private def frame(glfw: Glfw, frames: VulkanFrames, picture: VulkanImage, surfaces: ArraySeq[VulkanWindowSurface], vsync: Boolean): GlfwMeasuredFrame = {
    val begun = System.nanoTime()
    frames.await()
    val awaited = System.nanoTime()
    surfaces.head.acquire(vsync)
    surfaces.tail.foreach(_.acquire(vsync, timeoutNs = 0L))
    val acquired = System.nanoTime()
    glfw.poll()
    val shown = surfaces.count(_.image != null)
    val recorded = System.nanoTime()
    frames.frame(list => surfaces.foreach(list.show(picture.whole, _)))
    val presented = System.nanoTime()
    GlfwMeasuredFrame(begun, acquireNs = acquired - awaited, cpuNs = presented - recorded, inputNs = presented - acquired, shown)
  }

  private def text(ns: ArraySeq[Long]): String = {
    val sorted = ns.sorted
    "%.2f %.2f".formatLocal(java.util.Locale.ROOT, sorted(sorted.length / 2) / 1e6, sorted.last / 1e6)
  }
}


final case class GlfwMeasuredFrame(begunNs: Long, acquireNs: Long, cpuNs: Long, inputNs: Long, shown: Int)

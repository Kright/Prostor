package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.VulkanTestFaults.failing
import me.kright.prostor.vulkan.VulkanTestPictures.*
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.KHRSurface.{VK_ERROR_SURFACE_LOST_KHR, VK_PRESENT_MODE_FIFO_KHR}
import org.lwjgl.vulkan.KHRSwapchain.{VK_ERROR_OUT_OF_DATE_KHR, vkAcquireNextImageKHR}
import org.lwjgl.vulkan.VK10.*
import org.lwjgl.vulkan.VkFenceCreateInfo

import java.nio.{ByteBuffer, ByteOrder}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What a window shows, whatever makes windows. Without the wait for the display where that is not the matter: one that sleeps holds a
 * present for a second. */
abstract class VulkanWindowTests extends VulkanTestWindows {
  private val momentNs = 20_000_000L

  deviceTest("a picture comes into windows of its size, larger and smaller, as it is; one submit shows them all") {
    withScope { scope =>
      val frames = scope(new VulkanFrames)
      val picture = quarters(scope, 16, 8)
      val surfaces = Seq((16, 8), (64, 16), (4, 4)).map((width, height) => surfaceOf(scope, width, height))
      val seen = surfaces.map(surface => scope(new VulkanReadback(s"${surface.label}/seen", surface.window.width * surface.window.height * 4)))
      // more often than a window has images
      for (_ <- 0 until 6) {
        frames.await()
        assert(surfaces.map(_.acquire(vsync = false)) == Seq(true, true, true))
        frames.frame { list =>
          surfaces.foreach(list.show(picture.whole, _))
          surfaces.zip(seen).foreach((surface, readback) => list.read(surface.image.nn, readback))
        }
        assert(surfaces.map(_.image) == Seq(null, null, null))
        for ((surface, readback) <- surfaces.zip(seen)) {
          assertQuarters(bytes(readback), surface.swapchain.nn)
        }
      }
      assert(surfaces.map(_.swapchain.nn.format).forall(format => format == VulkanFormat.Bgra8 || format == VulkanFormat.Rgba8))
      assert(VulkanTestRecords.labelsOf(frames.history.completed.nn.record).take(3) == surfaces.map(_.label))
    }
  }

  deviceTest("a pass draws into the image of the window after `show`, over a part of it") {
    withScope { scope =>
      val picture = quarters(scope, 16, 8)
      val surface = surfaceOf(scope, 16, 8)
      val seen = scope(new VulkanReadback("test/seen", bytes = 16 * 8 * 4))
      for (_ <- 0 until 4) {
        assert(surface.acquire(vsync = false))
        val image = surface.image.nn
        device.queue.run("test/over") { list =>
          list.show(picture.whole, surface)
          list.render(new VulkanRenderPass("over", ArraySeq(VulkanAttachment(image, VulkanLoad.Clear(1f, 0f, 1f, 1f)))), 0, 0, 8, 8)(_ => ())
          list.read(image, seen)
        }
        val texels = bytes(seen)
        val format = surface.swapchain.nn.format
        assert(rgb(texels, format, 0) == (255, 0, 255) && rgb(texels, format, 15) == (30, 240, 40))
      }
    }
  }

  deviceTest("every value of a channel is the same in the window") {
    withScope { scope =>
      val picture = scope(new VulkanImage(VulkanImageInfo("test/values", VulkanFormat.Rgba8, 256, 1)))
      upload(picture.whole, Array.tabulate(256)(i => Seq(i, 255 - i, i / 2, 255).map(_.toByte)).flatten)
      val surface = surfaceOf(scope, 256, 1)
      assert(surface.acquire(vsync = false))
      val seen = shown(scope, picture, surface)
      for (i <- 0 until 256) assert(rgb(seen, surface.swapchain.nn.format, i) == (i, 255 - i, i / 2))
    }
  }

  deviceTest("a window has images of the signal that is asked for, there and back, or tells by name that it has none; every value comes into it as it is") {
    withScope { scope =>
      val surface = surfaceOf(scope, 64, 16)
      val values = Array.tabulate(64 * 16)(i => Seq(i, 1023 - i, i / 2))
      val pictures = VulkanSignal.values.map { signal =>
        val picture = scope(new VulkanImage(VulkanImageInfo(s"test/$signal", signal.format, 64, 16)))
        upload(picture.whole, values.flatMap(bytesOf(_, signal.format)))
        signal -> picture
      }.toMap
      def isShown: Boolean = {
        val bytes = shown(scope, pictures(surface.signal), surface)
        isSame(bytes, values.flatMap(bytesOf(_, surface.swapchain.nn.format)))
      }

      surface.tellLight(peak = 1000, black = 0.01)
      assert(surface.acquire(vsync = false) && surface.signal == VulkanSignal.Srgb8 && surface.refusal == null && isShown)
      val offered = surface.offered
      for (signal <- VulkanSignal.values ++ VulkanSignal.values.reverse) {
        surface.asked = signal
        assert((surface.refusal == null) == offered.contains(signal) && surface.offers(signal) == offered.contains(signal), "told before the image is there")
        assert(surface.acquire(vsync = false))
        if (offered.contains(signal)) assert(surface.signal == signal && surface.refusal == null)
        else {
          assert(surface.signal == VulkanSignal.Srgb8)
          assert(surface.refusal.nn == s"window 64x16: no $signal in this window, $device offers ${offered.mkString(", ")}")
        }
        val swapchain = surface.swapchain.nn
        for (other <- VulkanSignal.values) assert(swapchain.fits(64, 16, other, swapchain.mode) == (other == surface.signal))
        if (surface.signal.isHdr) {
          val refused = intercept[IllegalArgumentException](device.queue.run("test/wrong")(_.show(pictures(VulkanSignal.Srgb8).whole, surface))).getMessage
          assert(refused.contains(s"window 64x16 takes $signal, which is drawn into ${signal.format}") && refused.contains("is Rgba8"))
        }
        assert(isShown, signal)
      }
      info(s"$device: ${surface.surface.nn.formats.map((signal, format) => s"$signal in $format").mkString(", ")}")
    }
  }

  deviceTest("a window that is resized gets another swapchain, the other window keeps its own; one of the same size stays") {
    withScope { scope =>
      val picture = quarters(scope, 16, 8)
      val window = scope(open(16, 8))
      val resized = scope(new VulkanWindowSurface("resized", window))
      val other = surfaceOf(scope, 32, 32)
      def show(): Unit = {
        assert(resized.acquire(vsync = false) && other.acquire(vsync = false))
        device.queue.run("test/show") { list =>
          list.show(picture.whole, resized)
          list.show(picture.whole, other)
        }
      }

      show()
      val (before, ofOther) = (resized.swapchain.nn, other.swapchain.nn)
      show()
      assert(resized.swapchain.nn eq before)
      for ((width, height) <- Seq((40, 12), (8, 8), (16, 8))) {
        window.resize(width, height)
        show()
        assert((resized.swapchain.nn.width, resized.swapchain.nn.height) == (width, height))
        assert(resized.acquire(vsync = false))
        assertQuarters(shown(scope, picture, resized), resized.swapchain.nn)
      }
      assert(other.swapchain.nn eq ofOther)
      assert(before.state == VulkanSwapchainState.OutOfDate && window.surfacesMade == 1)
    }
  }

  deviceTest("without the wait for the display the mode is another where the window has one, and back") {
    withScope { scope =>
      val picture = quarters(scope, 16, 8)
      val surface = surfaceOf(scope, 16, 8)
      val modes = for (vsync <- Seq(true, false, false, true)) yield {
        assert(surface.acquire(vsync))
        shown(scope, picture, surface)
        surface.swapchain.nn.mode
      }
      val unsynced = surface.surface.nn.unsyncedMode
      assert(modes == Seq(VK_PRESENT_MODE_FIFO_KHR, unsynced, unsynced, VK_PRESENT_MODE_FIFO_KHR))
    }
  }

  deviceTest("a window without an area gets no image and nothing is shown in it; one is closed while the other lives") {
    withScope { scope =>
      val frames = scope(new VulkanFrames)
      val picture = quarters(scope, 16, 8)
      val window = scope(open(16, 8))
      val minimized = scope(new VulkanWindowSurface("minimized", window))
      val other = surfaceOf(scope, 32, 32)
      def frame(): (Boolean, Boolean) = {
        frames.await()
        val got = (minimized.acquire(vsync = false), other.acquire(vsync = false))
        frames.frame { list =>
          list.show(picture.whole, minimized)
          list.show(picture.whole, other)
        }
        got
      }

      window.isMinimized = true
      assert(frame() == (false, true) && minimized.swapchain == null && minimized.image == null)
      window.isMinimized = false
      assert(frame() == (true, true))
      window.isMinimized = true
      assert(frame() == (false, true))
      window.isMinimized = false
      assert(frame() == (true, true))

      minimized.close()
      minimized.close()
      assert(minimized.isClosed && !device.lifetimes.live.exists(_.label.startsWith("minimized")))
      assert(intercept[IllegalArgumentException](minimized.acquire(vsync = false)).getMessage == "minimized is closed")
      for (_ <- 0 until 4) {
        frames.await()
        assert(other.acquire(vsync = false))
        frames.frame(_.show(picture.whole, other))
      }
    }
  }

  deviceTest("an image waits for its submit through a list that was dropped, a submit without it and a size that has changed") {
    withScope { scope =>
      val picture = quarters(scope, 16, 8)
      val window = scope(open(16, 8))
      val surface = scope(new VulkanWindowSurface("window", window))
      assert(surface.acquire(vsync = false))
      val image = surface.image.nn
      intercept[IllegalStateException] {
        device.queue.run("test/dropped") { list =>
          list.show(picture.whole, surface)
          throw new IllegalStateException("on purpose")
        }
      }
      device.queue.run("test/without")(_ => ())
      window.resize(20, 8)
      assert(surface.acquire(vsync = false) && (surface.image.nn eq image))
      assertQuarters(shown(scope, picture, surface), surface.swapchain.nn)
      assert(surface.acquire(vsync = false) && surface.swapchain.nn.width == 20)
    }
  }

  deviceTest("a swapchain out of date is made again in the same call, and a lost surface too") {
    withScope { scope =>
      val picture = quarters(scope, 16, 8)
      val window = scope(open(16, 8))
      val surface = scope(new VulkanWindowSurface("window", window))
      for ((result, surfaces) <- Seq((VK_ERROR_OUT_OF_DATE_KHR, 1), (VK_ERROR_SURFACE_LOST_KHR, 2), (VK_ERROR_OUT_OF_DATE_KHR, 2))) {
        assert(surface.acquire(vsync = false))
        val before = surface.swapchain.nn
        shown(scope, picture, surface)
        before.presented(result)
        assert(surface.acquire(vsync = false) && (surface.swapchain.nn ne before) && window.surfacesMade == surfaces)
        assertQuarters(shown(scope, picture, surface), surface.swapchain.nn)
      }
    }
  }

  deviceTest("a window whose surface cannot be made for a while gets no image, and one when it can be") {
    withScope { scope =>
      val picture = quarters(scope, 16, 8)
      val window = scope(open(16, 8))
      val surface = scope(new VulkanWindowSurface("window", window))
      assert(surface.acquire(vsync = false))
      shown(scope, picture, surface)
      window.isLost = true
      surface.swapchain.nn.presented(VK_ERROR_SURFACE_LOST_KHR)
      assert(!surface.acquire(vsync = false) && !surface.acquire(vsync = false) && surface.surface == null && surface.swapchain == null)
      device.queue.run("test/nothing")(_.show(picture.whole, surface))
      window.isLost = false
      assert(surface.acquire(vsync = false))
      assertQuarters(shown(scope, picture, surface), surface.swapchain.nn)
    }
  }

  deviceTest("a window that is not ready holds the others for no time, and itself for its timeout") {
    withScope { scope =>
      val picture = quarters(scope, 16, 8)
      val window = scope(open(16, 8))
      val busy = scope(new VulkanWindowSurface("busy", window))
      val other = surfaceOf(scope, 32, 32)
      assert(busy.acquire(vsync = false) && other.acquire(vsync = false))
      device.queue.run("test/both") { list =>
        list.show(picture.whole, busy)
        list.show(picture.whole, other)
      }
      takeAllImages(busy.swapchain.nn)
      assert(!busy.acquire(vsync = false, timeoutNs = 0L) && busy.image == null)

      assert(other.acquire(vsync = false))
      val begun = System.nanoTime()
      assert(!busy.acquire(vsync = false, timeoutNs = 0L))
      val skipped = System.nanoTime()
      assert(!busy.acquire(vsync = false, timeoutNs = momentNs))
      val waited = System.nanoTime() - skipped
      assert(skipped - begun < momentNs / 2 && waited >= momentNs && waited < 10 * momentNs)
      device.queue.run("test/other") { list =>
        list.show(picture.whole, busy)
        list.show(picture.whole, other)
      }
      assert(other.image == null && busy.swapchain.nn.state == VulkanSwapchainState.Good)

      window.resize(20, 8)
      assert(busy.acquire(vsync = false))
      assertQuarters(shown(scope, picture, busy), busy.swapchain.nn)
    }
  }

  deviceTest("a window is closed on a lost device while the display has not let its image go") {
    withScope { scope =>
      val surface = surfaceOf(scope, 16, 8)
      assert(!failing(device, "vkWaitForFences", VK_TIMEOUT)(surface.acquire(vsync = false)))
      failing(device, "vkWaitForFences", VK_ERROR_DEVICE_LOST)(surface.close())
      assert(surface.swapchain == null && surface.surface == null)
    }
  }

  deviceTest("the image of a window is sampled by no shader, and a time below zero is no timeout") {
    withScope { scope =>
      val surface = surfaceOf(scope, 16, 8)
      assert(surface.acquire(vsync = false))
      val image = surface.image.nn
      val why = "rests as Present and not as Sampled, a shader reads a copy of it"
      assert(intercept[IllegalArgumentException](image.texture).getMessage == s"requirement failed: $image $why")
      assert(intercept[IllegalArgumentException](image.textureArray).getMessage.endsWith(why))
      assert(intercept[IllegalArgumentException](surface.acquire(timeoutNs = -1L)).getMessage == "window 16x8: a timeout of -1 ns")
    }
  }

  deviceTest("what a window cannot show is refused by name, and the next frame is shown") {
    withScope { scope =>
      val picture = quarters(scope, 16, 8)
      val surface = surfaceOf(scope, 16, 8)
      val decoded = scope(new VulkanImage(VulkanImageInfo("test/srgb", VulkanFormat.Rgba8Srgb, 16, 8)))
      val sampled = scope(new VulkanImage(VulkanImageInfo("test/samples", VulkanFormat.Rgba8, 16, 8, samples = 4, target = true)))
      def record(from: VulkanImage = picture): VulkanCommandList = device.queue.record("test/list")(_.show(from.whole, surface))
      assert(surface.acquire(vsync = false))

      assert(intercept[IllegalArgumentException](record(decoded)).getMessage.contains("test/srgb is Rgba8Srgb, a copy of it in window 16x8 would be decoded"))
      assert(intercept[IllegalArgumentException](record(sampled)).getMessage.contains("test/samples has 4 samples"))
      val twice = intercept[IllegalArgumentException](device.queue.run("test/twice") { list =>
        list.show(picture.whole, surface)
        list.show(picture.whole, surface)
      })
      assert(twice.getMessage == "the list \"test/twice\" shows in window 16x8 twice")

      val lists = Seq.fill(2)(record())
      val together = intercept[IllegalStateException](device.queue.submit(lists*))
      assert(together.getMessage.matches("the list \"test/list\" shows in window 16x8/image \\d, and so does another list of this submit"))
      device.queue.submit(lists(0))
      val late = intercept[IllegalStateException](device.queue.submit(lists(1)))
      assert(late.getMessage.matches("the list \"test/list\" shows in window 16x8/image \\d, which the window has back since the list was recorded"))
      lists(1).close()

      new VulkanTestThread("another")({
        assert(intercept[IllegalStateException](surface.acquire(vsync = false)).getMessage.contains("is called from"))
        assert(intercept[IllegalStateException](surface.close()).getMessage.contains("is called from"))
        assert(intercept[IllegalStateException](record()).getMessage.contains("is called from"))
      }).join()

      assert(surface.acquire(vsync = false))
      val closedOver = record()
      surface.close()
      assert(intercept[IllegalStateException](device.queue.submit(closedOver)).getMessage.contains("which the window has back"))
      closedOver.close()
      val afterClose = intercept[IllegalStateException](device.queue.run("test/after")(_.show(picture.whole, surface)))
      assert(afterClose.getMessage == "the list \"test/after\" uses window 16x8, which is closed")
    }
  }

  deviceTest("a window knows the surface that shows in it, takes no second one and is free for another when that is closed") {
    withScope { scope =>
      val picture = quarters(scope, 16, 8)
      val window = scope(open(16, 8))
      assert(window.surface == null)
      val first = scope(new VulkanWindowSurface("first", window))
      assert(window.surface.nn eq first)
      val refused = intercept[IllegalStateException](new VulkanWindowSurface("second", window))
      assert(refused.getMessage == "second: first shows in this window already, and a window has one surface at a time")
      assert((window.surface.nn eq first) && window.surfacesMade == 1)

      first.close()
      assert(window.surface == null)
      val next = scope(new VulkanWindowSurface("next", window))
      assert(next.acquire(vsync = false))
      assertQuarters(shown(scope, picture, next), next.swapchain.nn)
    }
  }

  cardTest("a present that fails as a whole is told by its cause to all who wait, and nothing more is sent") { card =>
    withScope { scope =>
      given device: VulkanDevice = scope(new VulkanDevice(card.instance, on = card))
      val picture = quarters(scope, 16, 8)
      val surfaces = Seq(16, 32).map(size => surfaceOf(scope, size, size))
      assert(surfaces.forall(_.acquire(vsync = false)))
      val refused = intercept[VulkanException] {
        failing(device, "vkQueuePresentKHR", VK_ERROR_OUT_OF_HOST_MEMORY) {
          device.queue.run("test/shown")(list => surfaces.foreach(list.show(picture.whole, _)))
        }
      }
      assert(refused.getMessage == "vkQueuePresentKHR: VK_ERROR_OUT_OF_HOST_MEMORY")
      new VulkanTestThread("a loader")({
        assert(intercept[VulkanException](upload(picture.whole, noise(picture.whole, seed = 1)).await()).getMessage.contains(refused.getMessage))
      }).join()
      assert(intercept[VulkanException](device.queue.run("test/more")(_ => ())).getMessage.contains(refused.getMessage))
      assert(device.lifetimes.oldest.nn == "uploads")
    }
    card.instance.messages.throwKept()
  }

  cardTest("a device that shows nothing in windows refuses them by name, and a surface left open is a leak that is freed") { card =>
    withScope { scope =>
      given device: VulkanDevice = new VulkanDevice(card.instance, VulkanNeeds(without = Set(VulkanFeature.Swapchain)), card)
      scope(device)
      val refused = intercept[VulkanException](new VulkanWindowSurface("window", scope(open(16, 8))))
      assert(refused.getMessage.startsWith(s"window: $card shows nothing in windows, ask device.has(VulkanFeature.Swapchain) first"))
    }
    withScope { scope =>
      given device: VulkanDevice = new VulkanDevice(card.instance, on = card)
      val window = scope(open(16, 8))
      val left = new VulkanWindowSurface("left open", window)
      assert(left.acquire(vsync = false))
      val leak = intercept[VulkanLeakException](device.close())
      assert(leak.resources.map(_.label) == Seq("left open") && leak.getMessage.contains("left open: a window of 16x8, 0 B"))
      assert(window.surface == null)
    }
    card.instance.messages.throwKept()
  }

  /** as if the display kept them */
  private def takeAllImages(swapchain: VulkanSwapchain)(using VulkanDevice): Unit = Using.resource(MemoryStack.stackPush()) { stack =>
    val index = stack.mallocInt(1)
    var result = VK_SUCCESS
    while (result == VK_SUCCESS) {
      val fence = VulkanCall.handle("vkCreateFence")((stack, made) => vkCreateFence(device.vk, VkFenceCreateInfo.calloc(stack).sType$Default(), null, made))
      result = vkAcquireNextImageKHR(device.vk, swapchain.handle, momentNs, VK_NULL_HANDLE, fence, index)
      if (result == VK_SUCCESS) VulkanCall.check(vkWaitForFences(device.vk, fence, true, 1_000_000_000L), "vkWaitForFences")
      vkDestroyFence(device.vk, fence, null)
    }
    assert(result == VK_TIMEOUT || result == VK_NOT_READY)
  }

  private def surfaceOf(scope: CloseableScope, width: Int, height: Int)(using VulkanDevice): VulkanWindowSurface =
    scope(new VulkanWindowSurface(s"window ${width}x$height", scope(open(width, height))))

  /** red, green over blue, white */
  private def quarters(scope: CloseableScope, width: Int, height: Int)(using VulkanDevice): VulkanImage = {
    val image = scope(new VulkanImage(VulkanImageInfo("test/quarters", VulkanFormat.Rgba8, width, height)))
    upload(image.whole, (for (y <- 0 until height; x <- 0 until width; value <- quarter(x, y, width, height).toList) yield value.toByte).toArray)
    image
  }

  private def quarter(x: Int, y: Int, width: Int, height: Int): (Int, Int, Int, Int) = (x * 2 < width, y * 2 < height) match {
    case (true, true) => (250, 10, 20, 255)
    case (false, true) => (30, 240, 40, 255)
    case (true, false) => (50, 60, 230, 255)
    case (false, false) => (128, 128, 128, 255)
  }

  /** a texel of three numbers up to 1023 */
  private def bytesOf(texel: Seq[Int], format: VulkanFormat): Array[Byte] = {
    val Seq(red, green, blue) = texel: @unchecked
    val bytes = ByteBuffer.allocate(format.blockBytes).order(ByteOrder.LITTLE_ENDIAN)
    format match {
      case VulkanFormat.Rgba8 => Seq(red >> 2, green >> 2, blue >> 2, 255).foreach(value => bytes.put(value.toByte))
      case VulkanFormat.Bgra8 => Seq(blue >> 2, green >> 2, red >> 2, 255).foreach(value => bytes.put(value.toByte))
      case VulkanFormat.Rgb10A2 => bytes.putInt(3 << 30 | blue << 20 | green << 10 | red)
      case VulkanFormat.Bgr10A2 => bytes.putInt(3 << 30 | red << 20 | green << 10 | blue)
      case VulkanFormat.Rgba16Float => Seq(red / 80f, green / 80f, blue / 80f, 1f).foreach(value => bytes.putShort(java.lang.Float.floatToFloat16(value)))
      case _ => fail(s"no window is of $format")
    }
    bytes.array
  }

  /** the corners of each quarter but for those by the middle, where a scaled picture is mixed */
  private def assertQuarters(texels: Array[Byte], swapchain: VulkanSwapchain): Unit = {
    val (width, height) = (swapchain.width, swapchain.height)
    assert(texels.length == width * height * 4)
    for (x <- Seq(0, width - 1); y <- Seq(0, height - 1)) {
      val (red, green, blue, _) = quarter(x, y, width, height)
      assert(rgb(texels, swapchain.format, y * width + x) == (red, green, blue))
    }
  }

  private def rgb(texels: Array[Byte], format: VulkanFormat, texel: Int): (Int, Int, Int) = {
    val values = (0 until 3).map(i => texels(texel * 4 + i) & 0xff)
    if (format == VulkanFormat.Bgra8) (values(2), values(1), values(0)) else (values(0), values(1), values(2))
  }

  /** what the window has after a list that shows the picture in it */
  private def shown(scope: CloseableScope, picture: VulkanImage, surface: VulkanWindowSurface)(using VulkanDevice): Array[Byte] = {
    val into = surface.image.nn
    val seen = scope(new VulkanReadback("test/seen", into.bytes))
    device.queue.run("test/shown") { list =>
      list.show(picture.whole, surface)
      list.read(into, seen)
    }
    bytes(seen)
  }
}

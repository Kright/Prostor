package me.kright.prostor.engine

import me.kright.prostor.view.{DisplayArea, GlslDeviceSuite}
import me.kright.prostor.loading.HeldExecutor
import me.kright.prostor.tone.{CanvasImages, DisplayCanvas, PlainTone, Screen}
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.{VulkanSignal, VulkanTestThread}

import scala.collection.immutable.ArraySeq

class SettingsChangeSuite extends GlslDeviceSuite {
  deviceTest("a change that is closed while its images are made waits for them and closes them") {
    withScope { scope =>
      val canvas = scope(new DisplayCanvas("test", scope(new PlainTone(glsl)), ArraySeq(DisplayArea(0, 0, 32, 16))))
      val executor = new HeldExecutor
      @volatile var isMaking, mayEnd = false
      @volatile var made: CanvasImages | Null = null

      // as a driver, it does not mind an interrupt
      def make(settings: AppSettings, signals: ArraySeq[VulkanSignal]): CanvasImages = {
        isMaking = true
        while (!mayEnd) Thread.onSpinWait()
        val images = canvas.make(settings.samples, settings.color, settings.scale, settings.border, signals)
        made = images
        images
      }

      val change = new SettingsChange(AppSettings(), new AppLimits(device.physical), canvas, () => ArraySeq(new AppWindow(null, null, "test", 32, 16)), _ => true, make, lods = null, executor, isAtOnce = false)
      change.ask(AppSettings(samples = 1))
      change.update(mayBegin = true)
      val running = executor.begin()
      while (!isMaking) Thread.onSpinWait()
      val closing = new VulkanTestThread("closing")(change.close())
      while (closing.thread.isAlive && !(closing.thread.getState eq Thread.State.WAITING)) Thread.onSpinWait()
      val hasWaited = closing.thread.isAlive
      mayEnd = true
      closing.join()
      running.join()
      assert(hasWaited && made.nn.picture.color.isClosed && !canvas.picture.color.isClosed)
    }
  }

  deviceTest("a window that comes to a display of another signal is a change nobody asked for; if it cannot be made it is not tried again until something is asked for") {
    withScope { scope =>
      val canvas = scope(new DisplayCanvas("test", scope(new PlainTone(glsl)), ArraySeq(DisplayArea(0, 0, 32, 16))))
      val settings = AppSettings().withScreen("right", Screen(VulkanSignal.Hdr10, peak = 1000))
      var window = new AppWindow(null, null, "left", 32, 16)
      var made = 0

      def make(settings: AppSettings, signals: ArraySeq[VulkanSignal]): CanvasImages = {
        made += 1
        if (made == 1) throw new IllegalStateException("no memory")
        canvas.make(settings.samples, settings.color, settings.scale, settings.border, signals)
      }

      val change = scope(new SettingsChange(settings, new AppLimits(device.physical), canvas, () => ArraySeq(window), _ => true, make, lods = null, _ => (), isAtOnce = true))
      change.update(mayBegin = true)
      assert(made == 0)
      window = new AppWindow(null, null, "right", 32, 16)
      for (_ <- 0 until 3) change.update(mayBegin = true)
      assert(made == 1 && change.failure.nn.getMessage == "no memory" && change.asked == settings && window.shownOn == Screen.neutral)
      change.ask(settings)
      change.update(mayBegin = true)
      assert(made == 2 && window.shownOn == settings.screen("right") && canvas.screens == ArraySeq(window.shownOn))
      assert(canvas.shown(0).info.format == VulkanSignal.Hdr10.format && change.failure == null)
    }
  }
}

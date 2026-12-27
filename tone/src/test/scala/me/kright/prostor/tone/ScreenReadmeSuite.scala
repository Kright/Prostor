package me.kright.prostor.tone

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.view.{Camera, HdrPicture, Viewpoint}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

/** The example of "Screens" in `tone/README.md`. */
class ScreenReadmeSuite extends VulkanGlslSuite, VulkanHeadlessWindows {
  deviceTest("a picture shown in a window by HDR, or by sRGB where there is none") {
    withScope { scope =>
      val picture = scope(new HdrPicture("main", width = 1280, height = 800))
      val viewpoint = Viewpoint(Camera(Pga3dMotor.id, fovY = 1.0, aspect = 1.6), picture)
      val tone = scope(new EyeTone(glsl, scope(new Glare(glsl))))
      val window = scope(open(1280, 800))
      device.queue.run("drawn") { list =>
        list.render(picture.cleared)(render => ())
        picture.resolve(list)
      }

      val surface = scope(new VulkanWindowSurface("main", window))
      surface.asked = VulkanSignal.Hdr10
      val mine = Screen(VulkanSignal.Hdr10, peak = 1000)
      val shownIn = VulkanSignal.values.map(signal => scope(new VulkanImage(VulkanImageInfo(s"shown/$signal", signal.format, 1280, 800, target = true))))

      surface.acquire(vsync = false)
      val screen = mine.sent(surface.signal)
      val into = shownIn(surface.signal.ordinal)
      surface.tellLight(screen.peak, screen.black)
      device.queue.run("frame") { list =>
        tone.prepare(list, viewpoint, picture, ArraySeq(screen))
        tone.draw(list, picture, into, screen)
        list.show(into.whole, surface)
      }
      assert(surface.signal == VulkanSignal.Hdr10 || surface.refusal != null && screen.headroom == 1)
    }
  }
}

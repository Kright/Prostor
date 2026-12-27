package me.kright.prostor.tone

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq

class EyeAllocationSuite extends VulkanGlslSuite, VulkanAllocationTests {
  private def oneDisplay(pose: Pga3dMotor): Viewpoint = {
    val camera = Camera(pose, fovY = 1, aspect = 3)
    Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, 0, 0, 96, 32)))
  }

  for ((name, look) <- ArraySeq[(String, Pga3dMotor => Viewpoint)]("one display" -> oneDisplay, "three displays" -> (TestCameras.cockpit(_, 32, 32)))) {
    deviceTest(s"a frame of a viewer who moves and turns, with a meter of another mean each frame, an adaptation, a glare of another strength each frame and a tone of another knee each frame for a screen that is corrected, used to the colour of light, and one without the glare, allocates nothing once warm: $name") {
      requireQuietFrames(look)
    }
  }

  private def requireQuietFrames(look: Pga3dMotor => Viewpoint)(using VulkanDevice): Unit = {
    withScope { scope =>
      val picture = scope(new HdrPicture("test", width = 96, height = 32))
      val way = ArraySeq.tabulate(64) { i =>
        look(Pga3dTranslator.addVector(Pga3dVector(1000 + i, 0.3 * i, -7 * i)).geometric(Pga3dRotor(Math.cos(0.1 * i), 0, Math.sin(0.1 * i), 0)))
      }
      val glare = scope(new Glare(glsl))
      val meter = scope(new Meter(glsl, glare, inFlight = 1))
      meter.readsColor = true
      val eye = new EyeAdaptation
      val moonlight = new LightColor
      val tone = scope(new EyeTone(glsl, glare))
      val (plainMeter, plainTone) = (scope(new Meter(glsl, inFlight = 1)), scope(new EyeTone(glsl)))
      val shown = scope(new VulkanImage(VulkanImageInfo("test/window", VulkanFormat.Rgba8, 96, 32, target = true)))
      val moonlit = Illuminance(0.026, 0.018, 0.011)
      val things = new VulkanRenderPass("test/things", ArraySeq(VulkanAttachment(picture.color.whole, VulkanLoad.Clear(0.01f, 0.01f, 0.01f, 1f))),
        VulkanAttachment(picture.depth.whole, VulkanLoad.ClearDepth(0.5f)))
      val screens = ArraySeq(Screen(VulkanSignal.Srgb10, white = 150, black = 0.1, gamma = 1.1, red = 0.9))
      requireQuiet { frame =>
        val viewpoint = way(frame % way.length)
        glare.strength = 0.5 * (frame % 8)
        meter.brightBias = 0.125 * (frame % 8)
        tone.highlightsFrom = 0.25 + 0.0625 * (frame % 8)
        eye.toLight = 0.1 + 0.1 * (frame % 8)
        eye.colorShare = 0.1 * (frame % 8)
        picture.exposure = eye.follow(meter.poll(), seconds = 0.01)
        moonlight.set(moonlit)
        tone.white = eye.followColor(if (frame % 2 == 0) moonlight else meter.color, seconds = 0.01)
        val ticket = device.queue.run("test/frame") { list =>
          list.render(things)(_ => ())
          picture.resolve(list)
          tone.prepare(list, viewpoint, picture, screens)
          meter.measure(list, viewpoint, picture)
          tone.draw(list, picture, shown, screens(0))
          plainMeter.measure(list, viewpoint, picture)
          plainTone.draw(list, picture, shown)
        }
        ticket.await()
      }
      assert(meter.color != null)
    }
  }
}

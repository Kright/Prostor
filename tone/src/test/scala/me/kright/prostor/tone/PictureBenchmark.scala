package me.kright.prostor.tone

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.Pad

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** What each step takes of the GPU, by timestamps, over a sphere before the sky: one display of 1280 x 800, three of 2560 x 1440. */
object PictureBenchmark {
  private val rounds = 300
  /** a GPU that saves power is not idle between them */
  private val inFlight = 1
  private val steps = ArraySeq("bench/plain", "meter", "bench/resolve_depth", "glare", "bench/eye", "bench/hdr", "bench/corrected")

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("cost of the picture", VulkanValidation.Off))
    for (card <- instance.devices) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, on = card))
      val camera = Camera(Pga3dMotor.id, fovY = 1.0, aspect = 1.6)
      for (viewpoint <- ArraySeq(Viewpoint(camera.eye, ArraySeq(ViewGroup(camera, 0, 0, 1280, 800))), TestCameras.cockpit(Pga3dMotor.id, 2560, 1440))) {
        for (seesColor <- Seq(false, true, false, true)) {
          val rounds = measured(viewpoint, seesColor)
          val texts = steps.indices.map { step =>
            val times = rounds.map(_(step)).drop(rounds.size / 2).sorted
            f"${steps(step)} ${times(times.size / 2) / 1e6}%.3f ms"
          }
          println(s"$device, ${viewpoint.groups.map(group => s"${group.width} x ${group.height}").mkString(", ")}${if (seesColor) ", used to the colour of light" else ""}: ${texts.mkString(", ")}")
        }
      }
    }
  }

  private def measured(viewpoint: Viewpoint, seesColor: Boolean)(using device: VulkanDevice): Seq[Seq[Long]] = withScope { scope =>
    val glsl = scope(new ShadercCompiler)
    val sun = DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(100_000, 95_000, 88_000))
    val sky = scope(new TestSpheres(glsl, new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2500, 2100, 1500), sun)))
    val picture = scope(new HdrPicture("bench", viewpoint.groups.map(group => group.x + group.width).max, viewpoint.groups(0).height))
    def shown(label: String, screen: Screen = Screen.neutral): VulkanImage =
      scope(new VulkanImage(VulkanImageInfo(label, screen.signal.format, picture.width, picture.height, target = true)))

    val (byPlain, byEye) = (shown("bench/plain"), shown("bench/eye"))
    val hdr = Screen(VulkanSignal.Hdr10, peak = 1000)
    val corrected = hdr.copy(black = 0.1, gamma = 1.1, saturation = 0.9, red = 0.95)
    val (onHdr, onCorrected) = (shown("bench/hdr", hdr), shown("bench/corrected", corrected))
    val plain = scope(new PlainTone(glsl))
    val glare = scope(new Glare(glsl))
    val meter = scope(new Meter(glsl, glare))
    val eye = scope(new EyeTone(glsl, glare))
    meter.readsColor = seesColor
    if (seesColor) eye.white = new LightColor(longs = 0.1, shorts = -0.5)
    val sphere = TestSphere(Pga3dVector(0, 0, 5), radius = 1f, Radiance(0.8, 0.8, 0.8), metallic = 0f, roughness = 0.5f, Pad())
    val submitted = ArrayBuffer.empty[(VulkanCommandList, VulkanTicket)]
    ArraySeq.tabulate(rounds) { round =>
      val list = device.queue.record("bench") { list =>
        sky.draw(list, viewpoint, picture, ArraySeq(sphere))
        plain.draw(list, picture, byPlain)
        glare.draw(list, viewpoint, picture)
        meter.measure(list, viewpoint, picture)
        eye.draw(list, picture, byEye)
        eye.draw(list, picture, onHdr, hdr)
        eye.draw(list, picture, onCorrected, corrected)
      }
      submitted.addOne((list, device.queue.submit(list)))
      val (done, ticket) = submitted(Math.max(round - inFlight, 0))
      ticket.await()
      val record = done.record
      steps.map(step => (0 until record.rowCount).filter(row => record.labelOf(row).startsWith(step)).map(record.gpuNsOf).sum)
    }
  }
}

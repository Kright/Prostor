package me.kright.prostor.light

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.sky.SkyEnvironment
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** What far lamps take of the GPU, by timestamps, and of the CPU that writes them; a half of them is behind the viewer. */
object LampBenchmark {
  private val rounds = 200

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("cost of lamps", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    for (card <- instance.devices if !card.toString.contains("llvmpipe")) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, on = card))
      val (width, height) = if (card.toString.contains("NVIDIA")) (2560, 1440) else (1280, 800)
      println(s"$device, $width x $height, ms of the GPU, of the CPU")
      val clear = ofDevice(new TestNight(glsl))
      val air = ofDevice(new TestNight(glsl, ofDevice(new SkyEnvironment(glsl))))
      def glow(direction: Pga3dVector): Double = 1000 * direction.z * direction.z + 50
      for (samples <- ArraySeq(4, 1); count <- ArraySeq(1000, 10_000)) {
        val picture = ofDevice(new HdrPicture("bench", width, height, samples = samples))
        for ((name, night, beam) <- ArraySeq(("cones, clear air", clear, Beam.point(1000)), ("pictures, clear air", clear, Beam.around(glow)), ("pictures, a sky", air, Beam.around(glow)))) {
          println(s"$samples samples, $count lamps, $name: ${cost(night, picture, count, beam)}")
        }
      }
    }
  }

  private def cost(night: TestNight, picture: HdrPicture, count: Int, beam: Beam)(using device: VulkanDevice): String = {
    val eye = Camera(Pga3dPoint(0, 1.5, 0), Pga3dVector(0, 0, 1), Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(0.9, picture.width.toDouble / picture.height))
    val random = new Random(1)
    val rows = ArraySeq.fill(count) {
      val z = random.between(100.0, 2500.0) * (if (random.nextBoolean()) 1 else -1)
      night.row(Pga3dPoint(random.between(-0.4, 0.4) * z, 7, z), beam, lens = 0.2)
    }
    val viewpoint = Viewpoint(eye, picture)
    val lamps = new FrameLamps
    val times = ArraySeq.fill(rounds) {
      var cpuNs = 0L
      val list = device.queue.record("bench") { list =>
        list.render(picture.cleared)(_ => ())
        val start = System.nanoTime()
        lamps.write(list, viewpoint, count)(i => rows(i))
        night.farLamps.draw(list, viewpoint, picture, lamps)
        cpuNs = System.nanoTime() - start
      }
      device.queue.submit(list).await()
      val record = list.record
      val row = (0 until record.rowCount).find(row => record.labelOf(row) == picture.kept.label).get
      (record.gpuNsOf(row), cpuNs)
    }.drop(rounds / 2)
    f"${times.map(_._1).sorted.apply(rounds / 4) / 1e6}%.4f, ${times.map(_._2).sorted.apply(rounds / 4) / 1e6}%.4f"
  }
}

package me.kright.prostor.sky

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.sky.TestSky.{towards, up}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.Pad

import scala.collection.immutable.ArraySeq

/** What a sky takes of the GPU, by timestamps, and of the CPU: its tables, and a picture that is half sky and half a rough thing in the air
 * over a [[PlainEnvironment]]. */
object SkyBenchmark {
  private val rounds = 200

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("cost of the sky", VulkanValidation.Off))
    for (card <- instance.devices if !card.toString.contains("llvmpipe")) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, on = card))
      println(s"$device")
      val glsl = ofDevice(new ShadercCompiler)
      val sky = ofDevice(new SkyEnvironment(glsl))
      tables(sky)
      val sun = DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(100_000, 95_000, 88_000))
      val plain = new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2500, 2100, 1500), sun)
      for ((width, height) <- ArraySeq((1280, 800), (7680, 1440)).take(if (card.toString.contains("NVIDIA")) 2 else 1)) {
        val ofSky = picture(glsl, sky, width, height)
        val ofPlain = picture(glsl, plain, width, height)
        println(f"$width x $height: the sky alone $ofSky, with PlainEnvironment $ofPlain ms: (the sky, a surface in the air)")
      }
    }
  }

  private val atZero = TestCameras.at(Pga3dPoint(0, 0, 0))

  private def tables(sky: SkyEnvironment)(using device: VulkanDevice): Unit = {
    val labels = ArraySeq("sky/transmittance", "sky/scattered", "sky/ground_light", "sky/seen", "sky/aerial", "sky/mirrored", "sky/illuminance")
    for ((elevation, moon) <- ArraySeq((30, null), (30, towards(200, 40)), (-6, null), (-12, null))) {
      sky.moon = moon
      val times = ArraySeq.tabulate(rounds) { i =>
        sky.planet = Planet.earth.hazy(30_000 + i)
        sky.sun = towards(180, elevation + i * 0.01)
        var cpuNs = 0L
        val list = device.queue.record("bench") { list =>
          val start = System.nanoTime()
          sky.write(list, atZero)
          cpuNs = System.nanoTime() - start
        }
        device.queue.submit(list).await()
        (gpuNs(list, labels), cpuNs)
      }.drop(rounds / 2)
      println(s"tables, ${if (moon == null) "the sun alone" else "the sun and the moon"} at $elevation degrees: " +
        labels.indices.map(k => f"${labels(k).drop(4)} ${median(times.map(_._1(k)))}%.4f").mkString(", ") + " ms of the GPU, " +
        f"${median(times.map(_._2))}%.4f of the CPU")
      val quiet = ArraySeq.tabulate(rounds) { _ =>
        var cpuNs = 0L
        device.queue.run("bench") { list =>
          val start = System.nanoTime()
          sky.write(list, atZero)
          cpuNs = System.nanoTime() - start
        }.await()
        cpuNs
      }
      println(f"nothing has changed: ${median(quiet)}%.4f ms of the CPU")
    }
  }

  /** milliseconds of a picture of the sky alone and of one full of a thing 1 km away */
  private def picture(compiler: ShaderCompiler, environment: Environment, width: Int, height: Int)(using device: VulkanDevice): (Double, Double) = {
    withScope { scope =>
      val spheres = scope(new TestSpheres(compiler, environment))
      val picture = scope(new HdrPicture("bench", width, height, samples = 1))
      val camera = Camera(Pga3dPoint(0, 1.7, 0), towards(30, 10), up, Pga3dViewWindow.symmetric(1.0, width.toDouble / height))

      def cost(sphere: TestSphere): Double = median(ArraySeq.fill(rounds) {
        val list = device.queue.record("bench")(spheres.draw(_, Viewpoint(camera, picture), picture, ArraySeq(sphere)))
        device.queue.submit(list).await()
        gpuNs(list, ArraySeq(picture.cleared.label)).head
      }.drop(rounds / 2))

      val behind = TestSphere(towards(210, 0) * 10, radius = 1f, Radiance(0.5, 0.5, 0.5), metallic = 0f, roughness = 0.6f, Pad())
      val wall = behind.copy(center = towards(30, 10) * 11_000, radius = 10_000f)
      (cost(behind), cost(wall))
    }
  }

  private def gpuNs(list: VulkanCommandList, labels: ArraySeq[String]): ArraySeq[Long] = {
    val record = list.record
    labels.map(label => (0 until record.rowCount).find(row => record.labelOf(row) == label).map(record.gpuNsOf(_)).getOrElse(0L))
  }

  private def median(ns: ArraySeq[Long]): Double = ns.sorted.apply(ns.size / 2) / 1e6
}

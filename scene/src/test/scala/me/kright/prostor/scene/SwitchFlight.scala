package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.{LinearColor, Material, Model, Placement}
import me.kright.prostor.tone.PlainTone
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.{Arena, ValueLayout}
import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.{Random, Using}

/** How much a switch between versions shows, for each width of the band and with one sample, over rocks and trees. The numbers are of an eye
 * that stands still while the error it allows grows as on a walk away: what changes then is a switch alone. The first argument is a part of
 * the name of a device, the second a folder for the frames of a slow flight, if they are wanted. */
object SwitchFlight {
  private val (width, height) = (1280, 720)
  private val frames = 240
  /** metres a frame: 6 m/s at 60 frames a second */
  private val step = 0.1
  /** of the error a frame: the same speed 50 m away, and five times as fast */
  private val growths = ArraySeq(step / 50, step / 10)

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("flight", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    val folder = args.lift(1).map(Path.of(_))
    for (card <- instance.devices if card.name.contains(args(0))) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, VulkanNeeds(), card))
      println(f"$device, ${width}x$height, $frames frames; changes of a pixel between frames, in 1/255 of what is shown")
      // with one sample the switch is hard for any band, and smaller only between finer versions
      val ways = ArraySeq((4, 0.0, 1.0), (4, 0.01, 1.0), (4, 0.02, 1.0), (4, 0.05, 1.0), (4, 0.0, 0.5), (1, 0.0, 1.0), (1, 0.0, 0.5), (1, 0.0, 0.25))
      for ((samples, band, error) <- ways) {
        for (growth <- growths) {
          val still = seen(glsl, samples, band, _ => TestScenes.at(0, 2, 0).pose, i => error * Math.pow(1 + growth, i), null)
          println(f"$samples samples, a band of ${band * 100}%.0f %%, an error of $error pixels that grows by ${100 * growth}%.1f %% a frame: ${told(still.pixels)}; ${still.gpuMs}%.2f ms of the GPU")
        }
        if (args.length > 1) {
          val folder = Path.of(args(1)).resolve(f"samples-$samples-band-${band * 100}%.0f-pixels-$error")
          seen(glsl, samples, band, i => TestScenes.at(0.01 * i, 2, step * i).pose, _ => error, folder)
        }
      }
    }
  }

  /** @param folder for the frames, or null
   * @return the pixels of each frame, four bytes each; the depth and the colour of the median frame */
  private def seen(glsl: ShaderCompiler, samples: Int, band: Double, eye: Int => Pga3dMotor, error: Int => Double, folder: Path | Null)
                  (using device: VulkanDevice): (pixels: ArraySeq[Array[Byte]], gpuMs: Double) = Using.resource(Arena.ofShared()) { arena =>
    given Arena = arena
    withScope { scope =>
      val sun = DirectionalLight(Pga3dVector(0.4, 0.8, -0.45).normalizedByNorm, Illuminance(60_000, 56_000, 50_000))
      val environment = new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2500, 2100, 1500), sun)
      val lods = new LodByError(pixels = 1, band)
      val scene = scope(new Scene(glsl, environment, HdrPicture.formats(samples), lods))
      val random = new Random(3)
      val grass = Material("grass", baseColor = LinearColor(0.12, 0.16, 0.05), roughness = 0.95)
      scene.add(scene.load(Model(MeshShapes.terrain(cells = 2, minX = -500, minZ = -100, side = 1000, (_, _) => -0.3), grass)), Pga3dMotor.id)
      scene.add(scene.load(SwitchShapes.rock()), field(random, 700))
      scene.add(scene.load(SwitchShapes.tree()), field(random, 350))
      val picture = scope(new HdrPicture("flight", width, height, samples = samples))
      picture.exposure = Exposure.ofEv100(14)
      val shown = scope(new VulkanImage(VulkanImageInfo("flight/shown", VulkanFormat.Rgba8, width, height, target = true)))
      val tone = scope(new PlainTone(glsl))
      val readback = scope(new VulkanReadback("flight/pixels", shown.whole.bytes))
      val times = new Array[Double](frames)
      val pixels = ArraySeq.tabulate(frames) { i =>
        lods.pixels = error(i)
        val list = device.queue.begin("flight")
        val draws = scene.prepass(list, scene.select(list, TestStreet.oneDisplay(eye(i), width, height)), picture)
        scene.opaque(list, draws)
        picture.resolve(list)
        tone.draw(list, picture, shown)
        list.read(shown.whole, readback)
        list.end()
        device.queue.submit(list).await()
        val record = list.record
        times(i) = (0 until record.rowCount).filter(row => Seq("depth_only", "color_over_depth").exists(record.labelOf(row).endsWith)).map(record.gpuNsOf).sum / 1e6
        val pixels = readback.await()
        if (folder != null) VulkanPng.save(width, height, pixels, folder.resolve(f"$i%04d.png"))
        pixels.toArray(ValueLayout.JAVA_BYTE)
      }
      (pixels, times.sorted.apply(frames / 2))
    }
  }

  private def field(random: Random, count: Int): FlatArray[Placement] = FlatArray.from(ArraySeq.fill(count) {
    val turn = random.nextDouble() * Math.PI
    val z = random.between(20.0, 330.0)
    val aside = 5 + z * 0.7 * random.nextDouble()
    val at = Pga3dVector(if (random.nextBoolean()) aside else -aside, 0, z)
    Placement(Pga3dTranslator.addVector(at).geometric(Pga3dRotor(s = Math.cos(turn), xy = 0, xz = Math.sin(turn), yz = 0)), random.between(0.6, 1.4))
  })

  private def told(shown: ArraySeq[Array[Byte]]): String = {
    val counts = new Array[Long](256)
    val largest = ArraySeq.range(1, frames).map { i =>
      var largest = 0
      for (pixel <- 0 until width * height) {
        var change = 0
        for (channel <- 0 until 3) {
          val at = 4 * pixel + channel
          change = Math.max(change, Math.abs((shown(i)(at) & 255) - (shown(i - 1)(at) & 255)))
        }
        counts(change) += 1
        largest = Math.max(largest, change)
      }
      largest
    }
    val over = (least: Int) => counts.drop(least + 1).sum / (frames - 1.0)
    f"the greatest ${largest.max}, in the median frame ${largest.sorted.apply(frames / 2)}; pixels a frame that change by over 8: ${over(8)}%.0f, 16: ${over(16)}%.0f, 32: ${over(32)}%.1f, 64: ${over(64)}%.1f"
  }
}

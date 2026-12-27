package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dRotor, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.{Model, Placement}
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer
import scala.util.{Random, Using}

/** What a switch between versions costs by the three ways of `scene/DESIGN.md`: A, the shader writes the mask; B, lists by masks,
 * a pipeline each; C, at once. MSAA 4, without validation. The first argument is a part of the name of a device; `large` measures 2560×1440. */
object SwitchBenchmark {
  private val rounds = 400

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("switch", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    val (width, height) = if (args.contains("large")) (2560, 1440) else (1280, 800)
    for (card <- instance.devices if card.name.contains(args(0))) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, VulkanNeeds(), card))
      println(s"$device, ${width}x$height, medians in ms: depth + colour")
      Using.resource(Arena.ofShared()) { arena =>
        given Arena = arena
        measure(glsl, "10 000 rocks", SwitchShapes.rock(), count = 10_000, step = 4, width, height)
        measure(glsl, "2500 trees", SwitchShapes.tree(), count = 2500, step = 8, width, height)
      }
    }
  }

  private def measure(glsl: ShaderCompiler, name: String, model: Model, count: Int, step: Double, width: Int, height: Int)
                     (using device: VulkanDevice): Unit = withScope { scope =>
    val sun = DirectionalLight(Pga3dVector(0.4, 0.8, -0.45).normalizedByNorm, Illuminance(60_000, 56_000, 50_000))
    val environment = new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2500, 2100, 1500), sun)
    val rule = new SomeSwitching
    val scene = scope(new Scene(glsl, environment, HdrPicture.formats(), rule))
    scene.add(scene.load(model), field(count, step))
    val picture = scope(new HdrPicture("bench", width, height))
    val viewpoint = TestStreet.oneDisplay(Pga3dTranslator.addVector(Pga3dVector(0, 6, -10)).toMotor, width, height)
    for (percent <- ArraySeq(0, 1, 10, 100)) withScope { ofShare =>
      rule.share = percent / 100.0
      rule.isHard = false
      val culled = read(scene, viewpoint, picture)
      val masked = ofShare(new MaskedDraws(scene.pipelines, scene.tables.objects.buckets, culled, picture.colorOverDepth.targets))
      val drawn = culled.rows.map(row => row.isSwitching -> row.shown(device.has(VulkanFeature.DrawIndirectCount)))
      val seen = drawn.map((isSwitching, commands) => commands.map(_.instanceCount).sum / (if (isSwitching) 2 else 1)).sum
      val switching = drawn.collect { case (true, commands) => commands.map(_.instanceCount).sum / 2 }.sum
      val triangles = drawn.flatMap(_._2).map(command => command.indexCount.toLong * command.instanceCount).sum / 3e6

      val times = mutable.LinkedHashMap[String, ArrayBuffer[(Double, Double)]]()
      // in turn, for the clocks of a device change
      for (_ <- 0 until rounds; way <- ArraySeq("A", "B", "C")) {
        rule.isHard = way == "C"
        val list = device.queue.begin("frame")
        val seen = scene.select(list, viewpoint)
        if (way == "B") masked.draw(list, seen, scene.culler, picture)
        else scene.opaque(list, scene.prepass(list, seen, picture))
        list.end()
        device.queue.submit(list).await()
        times.getOrElseUpdate(way, ArrayBuffer()) += ((gpuMs(list.record, "depth_only"), gpuMs(list.record, "color_over_depth")))
      }
      val medians = times.map((way, of) => f"$way ${median(of.map(_._1))}%.3f + ${median(of.map(_._2))}%.3f = ${median(of.map(_ + _))}%.3f")
      println(f"$name, $percent%% in the band ($switching of $seen in view, $triangles%.2f million triangles by A): ${medians.mkString("; ")}")
    }
  }

  private def field(count: Int, step: Double): FlatArray[Placement] = {
    val random = new Random(1)
    val side = Math.sqrt(count).toInt
    FlatArray.from(ArraySeq.tabulate(side * side) { i =>
      val turn = random.nextDouble() * Math.PI
      val at = Pga3dVector(step * (i % side - side / 2 + random.between(-0.3, 0.3)), 0, step * (i / side + random.between(-0.3, 0.3)))
      Placement(Pga3dTranslator.addVector(at).geometric(Pga3dRotor(s = Math.cos(turn), xy = 0, xz = Math.sin(turn), yz = 0)), scale = random.between(0.6, 1.4))
    })
  }

  private def read(scene: Scene, viewpoint: Viewpoint, picture: HdrPicture)(using device: VulkanDevice): Culled = withScope { scope =>
    var readback: CulledReadback | Null = null
    device.queue.run("bench/read") { list =>
      val seen = scene.select(list, viewpoint)
      readback = new CulledReadback(scope, list, seen, scene.prepass(list, seen, picture), CullView.ofDisplays(viewpoint))
    }
    readback.nn.await()
  }

  private def gpuMs(record: VulkanRecord, pass: String): Double = {
    (0 until record.rowCount).filter(row => record.labelOf(row).endsWith(pass)).map(record.gpuNsOf).sum / 1e6
  }

  private def median(times: ArrayBuffer[Double]): Double = times.takeRight(rounds / 2).sorted.apply(rounds / 4)
}

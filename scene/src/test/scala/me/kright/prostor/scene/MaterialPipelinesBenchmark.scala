package me.kright.prostor.scene

import me.kright.prostor.view.{DirectionalLight, HdrPicture, Illuminance, PlainEnvironment, Radiance}
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.scene.pipeline.MaterialPipelines
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.gametools.pga3d.Pga3dVector

import java.util.concurrent.{Callable, Executors}
import scala.collection.immutable.ArraySeq
import scala.jdk.CollectionConverters.*
import scala.util.Using

/** How long all pipelines of a scene are made: the standard type and three of its own, for a picture of 4 samples. The shaders have numbers that none had
 * before, so no cache of a driver knows them. */
object MaterialPipelinesBenchmark {
  private val times = 5

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("time of pipelines", VulkanValidation.Off))
    for (card <- instance.devices) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, on = card))
      measure(threads = 1)
      for (threads <- ArraySeq(1, 2, 4)) {
        val measured = ArraySeq.fill(times)(measure(threads)).sortBy(_.wall)
        val median = measured(times / 2)
        println(f"$device, $threads threads: ${median.wall}%.0f ms, of them GLSL ${median.glsl}%.0f and the driver ${median.driver}%.0f summed over threads, " +
          f"${median.pipelines} pipelines; the standard type alone ${measured.map(_.standard).sorted.apply(times / 2)}%.0f")
      }
    }
  }

  private def measure(threads: Int)(using VulkanDevice): (wall: Double, glsl: Double, driver: Double, pipelines: Int, standard: Double) = withScope { scope =>
    val glsl = new FreshCompiler(scope(new ShadercCompiler))
    val sun = DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(1, 1, 1))
    val environment = new PlainEnvironment(Radiance(1, 1, 1), Radiance(1, 1, 1), sun)
    val types = ArraySeq(TestTypes.tinted, TestTypes.tiled, TestTypes.swinging)
    val formats = HdrPicture.formats(samples = 4)
    val begun = System.nanoTime()
    val made = scope(new MaterialPipelines(glsl, environment.glsl, PlainLighting, types))
    val all = Using.resource(Executors.newFixedThreadPool(threads)) { executor =>
      val jobs = made.types.map(materialType => (() => {
        val from = System.nanoTime()
        (made.prepare(materialType.name, formats), (System.nanoTime() - from) / 1e6)
      }): Callable[(ArraySeq[VulkanPipeline], Double)])
      executor.invokeAll(jobs.asJava).nn.asScala.map(_.get.nn).to(ArraySeq)
    }
    val wall = (System.nanoTime() - begun) / 1e6
    val pipelines = all.flatMap(_._1).distinct
    (wall, glsl.spentNs.get / 1e6, pipelines.map(_.madeInNs).sum / 1e6, pipelines.size, all(0)._2)
  }
}

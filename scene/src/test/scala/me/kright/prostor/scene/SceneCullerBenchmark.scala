package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{TestCameras, Viewpoint}
import me.kright.prostor.scene.cull.SceneCuller
import me.kright.prostor.scene.gpu.SceneTables
import me.kright.prostor.scene.TestScenes.{at, cockpit, models, stand}
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer
import scala.util.Random

/** What a selection and its culling take in a frame in which nothing moves, without validation, on the devices whose names have the first
 * argument. */
object SceneCullerBenchmark {
  private val rounds = 20_000

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("culling", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    for (card <- instance.devices if card.name.contains(args.headOption.getOrElse(""))) {
      given device: VulkanDevice = scope(new VulkanDevice(instance, VulkanNeeds(), card))
      println(s"$device, us, medians")
      for (count <- ArraySeq(10, 1000, 100_000); displays <- ArraySeq(1, 3)) withScope(measure(glsl, count, displays, _))
    }
  }

  private def measure(glsl: ShaderCompiler, count: Int, displays: Int, scope: CloseableScope)(using device: VulkanDevice): Unit = {
    given Arena = Arena.ofAuto()

    val tables = scope(new SceneTables(glsl, SceneSizes(objects = count)))
    val culler = scope(new SceneCuller(tables, new LodByError(pixels = 1), glsl))
    val random = new Random(1)
    val viewpoint = cockpit(random, Pga3dPoint(0, 0, 0), displays)
    val views = CullView.ofDisplays(viewpoint)
    val center = viewpoint.position + viewpoint.groups.last.cameras(0).forward.normalizedByNorm * 300
    val of = models(random, tables)
    for (part <- 0 until 10; model = of(part % of.size)) {
      stand(tables, model, ArraySeq.fill(count / 10) {
        val place = center + TestCameras.vector(random, 500)
        at(place.x, place.y, place.z)
      }*)
    }
    device.queue.run("bench/first")(culler.select(_, viewpoint)).await()

    val times = mutable.LinkedHashMap[String, ArrayBuffer[Double]]()
    for (_ <- 0 until rounds) {
      val list = device.queue.begin("bench")
      val begun = System.nanoTime()
      val seen = culler.select(list, viewpoint)
      culler.cull(list, seen, views, samples = 4)
      times.getOrElseUpdate("CPU", ArrayBuffer()) += (System.nanoTime() - begun) / 1e3
      list.end()
      device.queue.submit(list).await()
      val passes = 0 until list.record.rowCount
      times.getOrElseUpdate("GPU", ArrayBuffer()) += passes.map(list.record.gpuNsOf(_)).sum / 1e3
      for (row <- passes) times.getOrElseUpdate(list.record.labelOf(row), ArrayBuffer()) += list.record.gpuNsOf(row) / 1e3
    }
    val medians = times.map((name, us) => f"$name ${us.takeRight(rounds / 2).sorted.apply(rounds / 4)}%.1f")
    println(s"$count objects, $displays displays: ${medians.mkString(", ")}")
  }
}

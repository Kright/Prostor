package me.kright.prostor.raytracing

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.view.{HdrPicture, Radiance, TestCameras}
import me.kright.prostor.model.{Material, Model}
import me.kright.prostor.scene.*
import me.kright.prostor.scene.TestScenes.at
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** What a `select` with rays and [[SceneRays.follow]] take of the CPU, and rays of the GPU, while structures are built and when nothing is left to build, without validation. The argument is a
 * part of the name of a device. */
object SceneRaysBenchmark {
  private val frames = 3000

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("rays", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    for (card <- instance.devices if card.name.contains(args(0)); (meshes, copies) <- Seq((100, 20), (390, 20), (390, 200))) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, VulkanNeeds(), card))
      given Arena = Arena.ofAuto()

      val random = new Random(1)
      val scene = ofDevice(new Scene(glsl, new Moonless(Radiance(1, 1, 1)), HdrPicture.formats(), new LodByError(pixels = 1)))
      for (i <- 0 until meshes) {
        val model = scene.load(Model(TestParts.mesh(random, s"soup $i", 600, triangleCount = 900, lods = 3), Material("plain")))
        scene.add(model, FlatArray.from(ArraySeq.fill(copies) {
          val place = TestCameras.vector(random, 170)
          at(place.x, 0.05 * place.y, place.z)
        }))
      }
      println(s"$device, $meshes meshes of 900, 300 and 100 triangles, medians in us")
      // the first ones are for HotSpot
      for (round <- 0 until 4) withScope(scope => measure(scene, scope(new SceneRays(glsl, scene)), isTold = round == 3))
    }
  }

  private def measure(scene: Scene, rays: SceneRays, isTold: Boolean)(using device: VulkanDevice): Unit = {
    val viewpoints = ArraySeq.tabulate(64)(i => TestCameras.cockpit(at(0.01 * i, 1, 0).pose, width = 2560, height = 1440))
    val (building, quiet) = (new FollowTimes, new FollowTimes)
    for (i <- 0 until frames) {
      var taken = 0L
      val list = device.queue.record("bench") { list =>
        val begun = System.nanoTime()
        rays.follow(list, scene.select(list, viewpoints(i % viewpoints.size)))
        taken = System.nanoTime() - begun
      }
      device.queue.submit(list).await()
      device.queue.flush()
      val rows = 0 until list.record.rowCount
      def gpuNs(label: String): Long = rows.filter(list.record.labelOf(_) == label).map(list.record.gpuNsOf(_)).sum
      val isBuilding = gpuNs("rays/bottoms") > 0 || gpuNs("rays/copies") > 0
      if (isBuilding || i > frames / 2) (if (isBuilding) building else quiet).add(taken, gpuNs("rays"))
    }
    if (isTold) {
      println(f"  ${rays.things}%6d things, ${rays.bytes / 1e6}%.1f MB, ${rays.pending} left to build")
      println(s"    ${building.count} frames that build or copy: $building")
      println(s"    quiet ones: $quiet")
    }
  }
}

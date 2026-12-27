package me.kright.prostor.light

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.matrix.*
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewMatrix4d}
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{HdrPicture, TestCameras}
import me.kright.prostor.scene.*
import me.kright.prostor.scene.TestScenes.{at, cockpit, models}
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** What culling for maps of shadows takes, and the draws of maps in which little is seen, without validation. The argument is a part of the
 * name of a device. */
object ShadowCullerBenchmark {
  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("cull shadows", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    for (card <- instance.devices if card.name.contains(args(0))) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, VulkanNeeds(), card))
      given Arena = Arena.ofAuto()

      println(s"$device, medians in us")
      val random = new Random(1)
      val scene = ofDevice(new Scene(glsl, TestNight.clear, HdrPicture.formats(), new LodByError(pixels = 1), compiling = ShaderCompiling.Beforehand))
      scene.prepare(ShadowImage.formats)
      for (model <- models(random, scene.tables); _ <- 0 until 10) {
        val block = TestCameras.vector(random, 500)
        scene.add(model, FlatArray.from(ArraySeq.fill(625) {
          val place = block + TestCameras.vector(random, 60)
          at(place.x, 0.05 * place.y, place.z)
        }))
      }
      val viewpoint = cockpit(random, Pga3dPoint(0, 0, 0), displays = 1)
      val culler = ofDevice(new ShadowCuller(glsl))
      val image = ofDevice(new ShadowImage("bench/map", side = 2048))
      for (count <- ArraySeq(1, 8, 32, 64, 128)) {
        val clips = ArraySeq.fill(count) {
          val middle = TestCameras.vector(random, 500)
          Pga3dViewMatrix4d.orthographic(Pga3dAABB(Pga3dPoint(-30, -30, -200), Pga3dPoint(30, 30, 0))) *
            Pga3dViewMatrix4d.view(Pga3dPoint(middle.x, 100, middle.z), forward = Pga3dVector(0.3, -1, 0.2), up = Pga3dVector(0, 0, 1))
        }
        val owner = new ExpectingOwner
        var recordNs = 0L
        var lists = 0

        def cull(list: VulkanCommandList): ShadowDraws = {
          val seen = scene.select(list, viewpoint)
          val draws = culler.begin(list, seen)
          for (clip <- clips) draws.add(clip, ViewKind.Shadow, owner, tag = 0, owner.expected)
          culler.cull(list, draws)
          draws
        }

        def draw(list: VulkanCommandList): Unit = {
          val draws = cull(list)
          val begun = System.nanoTime()
          draws.declareReads(list, scene)
          list.render(image.cleared) { render =>
            for (map <- clips.indices) {
              render.within(map % 32 * 64, map / 32 * 64, 64, 64)
              draws.draw(render, scene, map)
            }
          }
          recordNs += System.nanoTime() - begun
          lists += 1
        }

        val times = GpuTimes.of(ArraySeq(list => scene.select(list, viewpoint), list => cull(list), draw))
        println(f"$count%4d maps of 100 000 things: culling ${times(1) - times(0)}%.1f, ${owner.expected} commands at most in one, " +
          f"their draws into 64² each ${times(2) - times(1)}%.1f, recorded by the CPU in ${recordNs / 1e3 / lists}%.0f")
      }
    }
  }
}

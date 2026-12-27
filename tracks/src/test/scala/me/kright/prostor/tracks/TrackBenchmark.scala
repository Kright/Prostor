package me.kright.prostor.tracks

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena

/** What tracks cost on three displays of 2560×1440: those that lie still, by their pieces, beside as many ordinary meshes; those that grow; and layers over one another. */
object TrackBenchmark {
  private val frames = 600

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("tracks", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    val card = instance.devices.find(_.name.contains(args(0))).get
    given device: VulkanDevice = scope(new VulkanDevice(instance, VulkanNeeds(), card))
    println(s"$device; median of ${frames / 2} frames, µs: select of the CPU, culling, depth, colour of the GPU")
    for (_ <- 0 until 2) {
      measure(glsl, "a road without tracks")((_, _) => _ => ())
      for (pieces <- Seq(250, 1000)) {
        measure(glsl, s"$pieces pieces that lie still")((scene, scope) => {
          val tracks = laid(scene, scope, pieces)
          _ => tracks.advance(1.0 / 120)
        })
        measure(glsl, s"$pieces ordinary meshes of 64 vertices")((scene, _) => {
          given Arena = Arena.ofAuto().nn
          val material = TrackKind.rubber.material
          for (i <- 0 until pieces) {
            val strip = MeshShapes.terrain(cells = 7, minX = 0, minZ = 0, side = 0.2, (_, _) => 0.004)
            scene.add(scene.load(Model(strip, material)), Placement.at(i % 40 - 20, 0, 3 + i / 40 * 15))
          }
          _ => ()
        })
      }
      measure(glsl, "1000 pieces, and four wheels slide on")((scene, scope) => {
        val tracks = laid(scene, scope, 1000)
        val sources = Array.fill(4)(tracks.source())
        frame => {
          for (i <- sources.indices) sources(i).touch(Pga3dPoint(i, 0, 5 + 0.3 * frame), TestTrack.up, 0.2, 1)
          tracks.advance(1.0 / 120)
        }
      })
      for (layers <- Seq(1, 10, 40)) measure(glsl, s"$layers strips 3 m wide over one another before the eye")((scene, scope) => {
        val tracks = scope(new GroundTracks(scene, TrackKind.rubber, metres = 4000))
        for (_ <- 0 until layers) {
          val source = tracks.source()
          TestTrack.slide(tracks, source, metres = 30, step = 0.5, width = 3)(way => Pga3dPoint(0, 0, 1 + way))
          source.close()
        }
        _ => tracks.advance(1.0 / 120)
      })
    }
  }

  private def laid(scene: Scene, scope: me.kright.gametools.util.CloseableScope, pieces: Int): GroundTracks = {
    val from = System.nanoTime
    val tracks = scope(new GroundTracks(scene, TrackKind.rubber, metres = pieces * 15.5))
    println(f"  $pieces pieces are made in ${(System.nanoTime - from) / 1e6}%.0f ms")
    for (i <- 0 until pieces) {
      val source = tracks.source()
      TestTrack.slide(tracks, source, metres = 14.9, step = 0.5)(way => Pga3dPoint(i % 40 - 20, 0, 3 + i / 40 * 15 + way))
      source.close()
    }
    tracks
  }

  /** @param set makes what is measured; what it gives is done in each frame */
  private def measure(glsl: ShaderCompiler, what: String)(set: (Scene, me.kright.gametools.util.CloseableScope) => Int => Unit)(using device: VulkanDevice): Unit = withScope { scope =>
    given Arena = Arena.ofAuto().nn
    val noon = DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(60_000, 56_000, 50_000))
    val environment = new PlainEnvironment(Radiance(3000, 5000, 9000), Radiance(2500, 2100, 1500), noon)
    val picture = scope(new HdrPicture("tracks", 3 * 2560, 1440))
    val scene = scope(new Scene(glsl, environment, picture.colorOverDepth.targets, new LodByError(pixels = 1)))
    scene.add(scene.load(Model(MeshShapes.terrain(cells = 40, minX = -500, minZ = -500, side = 1000, (_, _) => 0.0), Material("road"))), Placement.id)
    val step = set(scene, scope)
    val viewpoint = TestCameras.cockpit(Placement.at(0, 1.2, 0).pose, 2560, 1440)
    val times = for (frame <- 0 until frames) yield {
      step(frame)
      val list = device.queue.begin("tracks")
      val from = System.nanoTime
      val seen = scene.select(list, viewpoint)
      val ofSelect = (System.nanoTime - from) / 1e3
      val draws = scene.prepass(list, seen, picture)
      scene.opaque(list, draws)
      list.end()
      device.queue.submit(list).await()
      val record = list.record
      def gpu(is: String => Boolean): Double = (0 until record.rowCount).filter(i => is(record.labelOf(i))).map(record.gpuNsOf).sum / 1e3
      Seq(ofSelect, gpu(_.contains("cull")), gpu(label => label.contains("depth") && !label.endsWith("color_over_depth")), gpu(_.endsWith("color_over_depth")))
    }
    val medians = times.drop(frames / 2).transpose.map(_.sorted.apply(frames / 4))
    println(f"$what%-55s ${medians.map(x => f"$x%7.1f").mkString(" ")}")
  }
}

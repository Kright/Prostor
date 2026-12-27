package me.kright.prostor.light

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.*
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.{Random, Using}

/** What the light of lamps and their shadows, by two filters, take of the whole pass that draws a [[TestTown]] with its houses, from the street and
 * from far, and the lamps on the CPU. The first argument is a part of the name of a device, then may come the width and the height. */
object LitBenchmark {
  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("light of lamps", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    given device: VulkanDevice = scope(new VulkanDevice(instance, on = instance.devices.find(_.name.contains(args(0))).get))
    val (width, height) = if (args.length > 2) (args(1).toInt, args(2).toInt) else if (device.toString.contains("NVIDIA")) (2560, 1440) else (1280, 800)
    println(s"$device, $width x $height, MSAA 4; a frame of opaque things, us")
    Using.resource(Arena.ofShared()) { arena =>
      given Arena = arena
      val picture = scope(new HdrPicture("bench", width, height, samples = 4))
      def looking(eye: Pga3dPoint, at: Pga3dVector): Viewpoint =
        Viewpoint(Camera(eye + Pga3dVector(0, TestTown.ground, 0), at, Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(0.9, width.toDouble / height)), picture)
      val views = ArraySeq(
        "from the street" -> looking(Pga3dPoint(1.5, 1.7, -300), Pga3dVector(0.05, 0, 1)),
        "a road seen from 30 m" -> looking(Pga3dPoint(20, 30, -200), Pga3dVector(-0.1, -0.6, 1)),
        "the town from 700 m" -> looking(Pga3dPoint(0, 300, -1100), Pga3dVector(0, -0.45, 1)),
        "the town from 2 km" -> looking(Pga3dPoint(0, 900, -2300), Pga3dVector(0, -0.42, 1)))
      val scene = scope(new Scene(glsl, TestNight.clear, HdrPicture.formats(), new LodByError(pixels = 1), lighting = LampLighting))
      scene.prepare(ShadowImage.formats)
      TestTown.build(scene)
      val culler = scope(new ShadowCuller(glsl))
      val placer = scope(new MapRowPlacer(glsl))
      for ((name, beam, reach) <- ArraySeq(("cones of 30 m", Beam.cone(1000, 1.1, 1.3), 30.0), ("cones of 63 m", Beam.cone(4000, 1.1, 1.3), 63.0))) {
        val volumes = TestTown.volumes(beam, reach)
        val rows = TestTown.poses().map(pose => LampRow.of(Lamp(beam, LampColor.white, reach), BeamPictures.none, Placement(pose), SeenArea.disc(0.3)))
        for ((view, viewpoint) <- views) {
          val (dark, lamps) = (new FrameLamps, new FrameLamps)
          for (i <- volumes.indices) lamps.still.put(i, volumes(i))
          Using.resource(new LampMaps(scene, placer, LampShadows(texelsAFrame = Int.MaxValue))) { maps =>
            println(s"$name, $view: ${cost(scene, viewpoint, picture, dark, lamps, rows, culler, maps)}")
          }
        }
      }
    }
  }

  /** medians, of a frame without lamps, of what they add and what their shadows add to that, and of the CPU that writes the lamps */
  private def cost(scene: Scene, viewpoint: Viewpoint, picture: HdrPicture, dark: FrameLamps, lit: FrameLamps, rows: ArraySeq[LampRow], culler: ShadowCuller, maps: LampMaps)(using device: VulkanDevice): String = {
    val cpuUs = ArrayBuffer[Double]()

    def drawMaps(list: VulkanCommandList, seen: SceneSelection, filter: ShadowFilter): Unit = {
      val draws = culler.begin(list, seen)
      maps.plan(list, seen, lit, draws)
      culler.cull(list, draws)
      maps.draw(list)
      maps.settings = maps.settings.copy(filter = filter)
      maps.write(list, seen)
    }

    for (_ <- 0 until 40) {
      device.queue.run("bench/maps")(list => drawMaps(list, scene.select(list, viewpoint), ShadowFilter.Tent7)).await()
      culler.tell()
    }
    require(maps.report.waiting == 0)

    def frame(lamps: FrameLamps, filter: ShadowFilter | Null)(list: VulkanCommandList): Unit = {
      val seen = scene.select(list, viewpoint)
      if (filter != null) drawMaps(list, seen, filter)
      val start = System.nanoTime()
      lamps.write(list, viewpoint, rows.size, maps = if (filter == null) null else maps)(i => rows(i))
      if ((lamps eq lit) && filter == null) cpuUs += (System.nanoTime() - start) / 1e3
      scene.opaque(list, scene.prepass(list, seen, picture), lamps)
    }

    val gpu = GpuTimes.of(ArraySeq(frame(dark, null), frame(lit, null), frame(lit, ShadowFilter.Tent7), frame(lit, ShadowFilter.Tent5)))
    f"${gpu(0)}%.0f; lamps ${gpu(1) - gpu(0)}%.0f; shadows ${gpu(2) - gpu(1)}%.0f, by 5x5 ${gpu(3) - gpu(1)}%.0f; CPU ${cpuUs.sorted.apply(cpuUs.size / 2)}%.0f"
  }
}

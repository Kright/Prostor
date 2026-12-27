package me.kright.prostor.light

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.{Camera, HdrPicture, ViewGroup, Viewpoint}
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.{Random, Using}

/** What the maps of the lamps of a [[TestTown]] take a frame, on the GPU and on the CPU: while all stands, while cars with headlamps go by, on a
 * drive, and all at once. The argument is a part of the name of a device. */
object LampMapsBenchmark {
  private val cars = 20

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("maps of lamps", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    given device: VulkanDevice = scope(new VulkanDevice(instance, on = instance.devices.find(_.name.contains(args(0))).get))
    println(s"$device, medians and the worst of a hundred, us")
    Using.resource(Arena.ofShared()) { arena =>
      given Arena = arena
      val scene = scope(new Scene(glsl, TestNight.clear, HdrPicture.formats(), new LodByError(pixels = 1), lighting = LampLighting))
      scene.prepare(ShadowImage.formats)
      TestTown.build(scene)
      val culler = scope(new ShadowCuller(glsl))
      val body = scene.load(Model(SolidMesh.box("car", Pga3dAABB(Pga3dPoint(-0.9, 0.2, -2), Pga3dPoint(0.9, 1.4, 2))), Material("car")))
      val street = Lamp(Beam.cone(1000, 1.1, 1.3), LampColor.white, reach = 30)
      val head = Lamp(Beam.cone(10_000, 0.3, 0.7), LampColor.white, reach = 60)
      val placeOf = (car: Int, frame: Int) => Pga3dPoint(1.8 * (car % 2) - 0.9, TestTown.ground, -150 + 15.0 * car + 0.4 * (frame % 600))
      val bodies = ArraySeq.tabulate(cars)(car => scene.add(body, Pga3dTranslator.addVector(placeOf(car, 0).toVectorUnsafe).toMotor))

      def measure(name: String, settings: LampShadows, drive: Boolean, moves: Boolean, forgets: Boolean): Unit = {
        val maps = scope(new LampMaps(scene, scope(new MapRowPlacer(glsl)), settings))
        val light = new FrameLamps
        for ((volume, i) <- TestTown.volumes(street.beam, street.reach).zipWithIndex) light.still.put(i, volume)
        val row = LampRow.of(street, BeamPictures.none, Placement.id, SeenArea.none)
        val (gpu, cpu, texels, faces) = (ArrayBuffer[Double](), ArrayBuffer[Double](), ArrayBuffer[Long](), ArrayBuffer[Int]())
        for (frame <- 0 until 1000) {
          if (moves) {
            for (car <- 0 until cars) {
              val place = placeOf(car, frame)
              scene.move(bodies(car), Pga3dTranslator.addVector(place.toVectorUnsafe).toMotor)
              for (side <- 0 until 2) {
                light.moving.put(1000 + 2 * car + side, head, Pga3dTranslator.addVector(Pga3dVector(place.x + side - 0.5, place.y + 0.7, place.z + 2.05)).toMotor)
                maps.except(1000 + 2 * car + side, scene.groupOf(bodies(car)))
              }
            }
          }
          val eye = Pga3dPoint(1.5, TestTown.ground + 1.7, -300 + (if (drive) 0.5 * (frame % 1000) else 0))
          val viewpoint = Viewpoint(eye, ArraySeq(ViewGroup(Camera(eye, Pga3dVector(0, 0, 1), Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(0.9, 16.0 / 9)), x = 0, y = 0, width = 1920, height = 1080)))
          if (forgets) maps.forget()
          var ns = 0L
          val list = device.queue.record("bench") { list =>
            val seen = scene.select(list, viewpoint)
            list.scope("maps") {
              val begun = System.nanoTime()
              val draws = culler.begin(list, seen)
              maps.plan(list, seen, light, draws)
              culler.cull(list, draws)
              maps.draw(list)
              maps.write(list, seen)
              ns = System.nanoTime() - begun
              faces += draws.size
              light.write(list, viewpoint, 1000 + 2 * cars, maps = maps)(_ => row)
              list.compute("rest")(_ => ())
            }
          }
          device.queue.submit(list).await()
          device.queue.flush()
          gpu += list.record.gpuNsOf((0 until list.record.rowCount).find(list.record.labelOf(_) == "maps").get) / 1e3
          cpu += ns / 1e3
          texels += maps.texelsDrawn
        }
        def told(all: ArrayBuffer[Double]): String = {
          val sorted = all.drop(500).sorted
          f"${sorted(250)}%.0f, ${sorted(494)}%.0f"
        }
        println(f"$name%-40s GPU ${told(gpu)}; CPU ${told(cpu)}; ${faces.drop(500).sum / 500.0}%.1f faces, ${texels.drop(500).sum / 500.0 / (1 << 20)}%.2f M texels a frame; " +
          f"${maps.bytes >> 20} MB, ${maps.report.wanted}%.0f wanted, ${maps.report.latest} frames late")
      }

      val all = LampShadows(texelsAFrame = Int.MaxValue)
      measure("all stands", LampShadows(), drive = false, moves = false, forgets = false)
      measure("20 cars go by with 40 headlamps", LampShadows(), drive = false, moves = true, forgets = false)
      measure("the same, without a budget", all, drive = false, moves = true, forgets = false)
      measure("a drive at 30 m/s among them", LampShadows(), drive = true, moves = true, forgets = false)
      measure("the same, 6 M texels a frame", LampShadows(texelsAFrame = 6 << 20), drive = true, moves = true, forgets = false)
      measure("the same, 6 M texels a frame, 40 MB", LampShadows(megabytes = 40, texelsAFrame = 6 << 20), drive = true, moves = true, forgets = false)
      measure("all maps", all, drive = false, moves = false, forgets = true)
    }
  }
}

package me.kright.prostor.light

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.{Pga3dAABB, Pga3dViewWindow}
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.view.{Camera, HdrPicture, ViewGroup, Viewpoint}
import me.kright.prostor.model.*
import me.kright.prostor.scene.*
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import java.lang.foreign.Arena
import java.util.concurrent.ForkJoinPool
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer
import scala.util.Using

/** What the loop pays for the lamps of ten [[TestTown]]s, 10 000 of 30 m, while the thousand of one of them comes or goes every hundred frames, and
 * then while all stand and the viewer drives at 80 m/s, and jumps by 1500 m every hundred frames. The arguments are a part of the name of a device and how many
 * rounds of each. */
object ComingLampsBenchmark {
  private val towns = 10
  private val period = 100

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("lamps that come", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    given device: VulkanDevice = scope(new VulkanDevice(instance, on = instance.devices.find(_.name.contains(args(0))).get))
    Using.resource(Arena.ofShared()) { arena =>
      given Arena = arena
      val scene = scope(new Scene(glsl, TestNight.clear, HdrPicture.formats(), new LodByError(pixels = 1), lighting = LampLighting))
      TestTown.build(scene)
      val lights = scope(new Lighting(glsl, scene, executor = ForkJoinPool.commonPool.nn))
      val maps = scope(new LightMaps(lights))
      val post = scene.load(Model(SolidMesh.box("post", Pga3dAABB(Pga3dPoint(-0.1, -0.1, -8), Pga3dPoint(0.1, 0.1, -0.1))), Material("post")))
      val lamp = Lamp(Beam.cone(1000, 1.1, 1.3), LampColor.white, reach = 30)
      val poses = TestTown.poses(1000 * towns)

      def come(town: Int): SceneNode = {
        val node = scene.add(post, FlatArray.from(poses.slice(1000 * town, 1000 * (town + 1)).map(Placement(_))))
        lights.add(lamp, node)
        node
      }

      val standing = ArrayBuffer.tabulate[SceneNode | Null](towns)(come)
      val (updates, draws, comings) = (ArrayBuffer[Double](), ArrayBuffer[Double](), ArrayBuffer[Double]())
      val rowsUs = ArrayBuffer[Double]()
      val rounds = args(1).toInt
      for (frame <- 0 until 3 * rounds * period) {
        val way = frame / (rounds * period)
        val turn = frame / period
        val town = 1 + turn / 2 % (towns - 1)
        val along = if (way == 0) 0.25 * (frame % 2400) else 80.0 / 60 * (frame % 1500)
        val eye = Pga3dPoint(1.5 + (if (way == 2) 1500 * (turn % 2) else 0), TestTown.ground + 1.7, -300 + along)
        val viewpoint = Viewpoint(eye, ArraySeq(ViewGroup(Camera(eye, Pga3dVector(0, 0, 1), Pga3dVector(0, 1, 0), Pga3dViewWindow.symmetric(0.9, 16.0 / 9)), x = 0, y = 0, width = 1920, height = 1080)))
        val begun = System.nanoTime()
        if (way == 0 && frame % period == 0) {
          val there = standing(town)
          if (there == null) standing(town) = come(town)
          else {
            scene.remove(there)
            standing(town) = null
          }
        }
        val added = System.nanoTime()
        lights.update()
        val updated = System.nanoTime()
        var drawnNs = 0L
        val list = device.queue.record("bench") { list =>
          val seen = scene.select(list, viewpoint)
          val before = System.nanoTime()
          lights.draw(list, seen, maps)
          drawnNs = System.nanoTime() - before
        }
        device.queue.submit(list).await()
        val record = list.record
        rowsUs += (0 until record.rowCount).filter(i => record.labelOf(i) == "lamps/place" || record.labelOf(i) == "lamps/maps/shown").map(record.gpuNsOf(_) / 1e3).sum
        device.queue.flush()
        comings += (added - begun) / 1e6
        updates += (updated - added) / 1e6
        draws += drawnNs / 1e6
      }

      def tell(name: String, way: Int, isTaken: Int => Boolean): Unit = {
        def told(all: ArrayBuffer[Double]): String = {
          val ofWay = rounds * period
          val sorted = (way * ofWay + ofWay / 2 until (way + 1) * ofWay).filter(i => isTaken(i % period)).map(all(_)).sorted
          f"${sorted(sorted.size / 2)}%.2f, ${sorted(sorted.size * 9 / 10)}%.2f, ${sorted.last}%.2f"
        }
        println(f"$name%-28s update ${told(updates)}; draw ${told(draws)}; both ${told(updates.zip(draws).map(_ + _))}")
      }
      println(f"us of the GPU for the places of maps, which are written each frame: ${rowsUs.sorted.apply(rowsUs.size / 2)}%.1f")
      println(s"$device, ms of the loop: median, nine of ten, the worst")
      tell("nothing comes", way = 0, _ >= 80)
      tell("the frame of a change", way = 0, _ == 0)
      tell("the next", way = 0, _ == 1)
      tell("those after it", way = 0, i => i > 1 && i < 60)
      tell("80 m/s", way = 1, _ => true)
      tell("the frame of a jump", way = 2, _ == 0)
      tell("the 30 after it", way = 2, i => i > 0 && i <= 30)
    }
  }
}

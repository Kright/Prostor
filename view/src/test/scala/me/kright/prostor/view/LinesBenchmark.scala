package me.kright.prostor.view

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

import scala.util.Random

/** What lines cost over 1280×800, other ones every frame: the CPU to add and to write them, the GPU to draw them. The argument is a part of the name of a device. */
object LinesBenchmark {
  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("lines", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    for (card <- instance.devices if card.name.contains(args(0))) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, VulkanNeeds(), card))
      println(s"$device")
      val picture = ofDevice(new HdrPicture("lines", 1280, 800))
      val viewpoint = Viewpoint(Camera(Pga3dMotor.id, fovY = 0.9, aspect = 1.6), picture)
      val lines = ofDevice(new Lines(glsl))
      val random = new Random(1)
      for (count <- Seq(1000, 10_000, 100_000)) {
        val points = Array.fill(count + 1)(Pga3dPoint(random.between(-20.0, 20.0), random.between(-12.0, 12.0), random.between(5.0, 60.0)))
        val times = Seq.fill(400) {
          val began = System.nanoTime()
          lines.clear()
          for (i <- 0 until count) {
            val from = points(i)
            lines.add(from, Pga3dPoint(from.x + 1, from.y + 1, from.z), LineColor.green)
          }
          val added = System.nanoTime()
          val list = device.queue.begin("lines")
          list.render(picture.cleared)(_ => ())
          val before = System.nanoTime()
          lines.draw(list, viewpoint, picture)
          val drawn = System.nanoTime()
          list.end()
          device.queue.submit(list).await()
          val record = list.record
          val gpuNs = (0 until record.rowCount).filter(record.labelOf(_).endsWith("kept")).map(record.gpuNsOf).sum
          Seq(added - began, drawn - before, gpuNs).map(_ / 1e3)
        }.drop(200)
        val Seq(adding, writing, onGpu) = Seq(0, 1, 2).map(i => times.map(_(i)).sorted.apply(100))
        println(f"$count lines: added in $adding%.0f µs, written in $writing%.0f µs, drawn in $onGpu%.0f µs")
      }
    }
  }
}

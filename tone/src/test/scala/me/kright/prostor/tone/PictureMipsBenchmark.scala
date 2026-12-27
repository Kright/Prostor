package me.kright.prostor.tone

import me.kright.prostor.glsl.ShadercCompiler
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope

/** What the mips of live pictures take of the GPU, beside a chain of blits. The argument is a part of the name of a device. */
object PictureMipsBenchmark {
  private val ofCar = Seq((200, 100), (200, 100), (300, 80), (640, 360), (320, 640), (480, 270))

  def main(args: Array[String]): Unit = withScope { scope =>
    val instance = scope(new VulkanInstance("mips", VulkanValidation.Off))
    val glsl = scope(new ShadercCompiler)
    for (card <- instance.devices if card.name.contains(args(0))) withScope { ofDevice =>
      given device: VulkanDevice = ofDevice(new VulkanDevice(instance, VulkanNeeds(), card))
      println(s"$device")
      val mips = ofDevice(new PictureMips(glsl))
      for ((name, sizes) <- Seq("a mirror of 200 x 100" -> ofCar.take(1), "six pictures of a car" -> ofCar, "1280 x 800" -> Seq((1280, 800)))) {
        val images = sizes.map { (width, height) =>
          ofDevice(new VulkanImage(VulkanImageInfo(name, VulkanFormat.Rgba16Float, width, height, mipLevels = VulkanImageInfo.fullMipLevels(width, height), target = true)))
        }
        val passes = images.map(new MipPasses(_))

        def microseconds(record: VulkanCommandList => Unit): Double = Seq.fill(400) {
          val list = device.queue.begin("mips")
          for (pass <- passes) list.use(pass.views(0), VulkanImageUse.CopyDestination)
          record(list)
          list.end()
          device.queue.submit(list).await()
          val rows = list.record
          (0 until rows.rowCount).map(rows.gpuNsOf).sum / 1e3
        }.drop(200).sorted.apply(100)

        val byPasses = microseconds(list => images.foreach(mips.fill(list, _)))
        val byBlits = microseconds(list => for (of <- passes; i <- of.passes.indices) list.blit(of.views(i), of.views(i + 1)))
        println(f"$name: $byPasses%.0f µs, by blits $byBlits%.0f µs")
      }
    }
  }
}

package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

class VulkanTableSuite extends VulkanDeviceSuite {
  private val textures = 4

  override protected def needs: VulkanNeeds = VulkanNeeds(textures = textures)

  deviceTest("a full table names itself, its size and who wanted a slot; each array has slots of its own") {
    withScope { scope =>
      val images = Seq.tabulate(textures)(i => scope(picture(s"test/$i")))
      assert(images.map(_.whole.texture.index).toSet == (0 until textures).toSet && device.table.size == textures)

      val late = scope(picture("test/late"))
      assert(intercept[VulkanException](late.whole.texture).getMessage ==
        s"test/late: the table is full, `textures` has 4 slots, the least of VulkanNeeds.textures, 4, and the limits of $device")
      assert(late.whole.storage.index >= 0)
    }
    device.queue.flush().await()
  }

  deviceTest("a slot is given again when no list that may read it is in flight, not at the close") {
    withScope { scope =>
      val gate = scope(new VulkanTestGate)
      val images = Seq.tabulate(textures)(i => picture(s"test/$i"))
      val slots = images.map(_.whole.texture)
      images.tail.foreach(scope(_))
      val next = scope(picture("test/next"))
      gate.holding {
        device.queue.run("test/in flight")(_ => images.head.close())
        device.queue.flush()
        assert(intercept[VulkanException](next.whole.texture).getMessage.startsWith("test/next: the table is full"))
      }
      device.queue.run("test/after")(_ => ()).await()
      assert(next.whole.texture == slots.head)
    }
    device.queue.flush().await()
  }

  deviceTest("of the free slots the one freed first is taken first") {
    def slotOfOne(): Int = {
      val image = picture("test/one")
      val slot = image.whole.texture.index
      image.close()
      device.queue.flush().await()
      slot
    }

    val slots = Seq.fill(3 * textures)(slotOfOne())
    assert(slots.take(textures).toSet == (0 until textures).toSet)
    assert(slots == Seq.tabulate(slots.size)(i => slots(i % textures)))
  }

  deviceTest("what is wrong with an index is said: too large, empty, of a closed image") {
    val image = picture("test/image")
    val slot = image.whole.texture.index
    assert(device.table.fault(GpuHandleKind.Texture, slot) == null)
    assert(device.table.fault(GpuHandleKind.Texture, textures).nn == "4, and `textures` has 4 slots")
    assert(device.table.fault(GpuHandleKind.StorageImage, -1).nn == "-1, and `storages` has 4 slots")

    image.close()
    assert(device.table.fault(GpuHandleKind.Texture, slot).nn == s"$slot, and in this slot of `textures` is test/image, which is closed")
    assert(intercept[IllegalStateException](image.whole.storage).getMessage == "test/image is closed and gets no slot in the table")
    device.queue.flush().await()
    assert(device.table.fault(GpuHandleKind.Texture, slot).nn == s"$slot, and this slot of `textures` is empty: what was there is closed")
  }

  deviceTest("a view that has no place in the table is refused by its label and what is wrong with it") {
    withScope { scope =>
      val info = VulkanImageInfo("test/image", VulkanFormat.Rgba8, 4, 4, mipLevels = 2, layers = 2)
      val layered = scope(new VulkanImage(info.copy(storage = true, viewFormats = ArraySeq(VulkanFormat.Rgba8Srgb))))
      val plain = scope(new VulkanImage(info.copy(label = "test/plain")))
      val samples = scope(new VulkanImage(info.copy(label = "test/samples", mipLevels = 1, layers = 0, samples = 4, target = true)))
      def refused(slot: => Any): String = intercept[IllegalArgumentException](slot).getMessage
      assert(refused(samples.whole.texture).contains("test/samples has 4 samples and no slot in the table: it is resolved first"))
      assert(refused(layered.whole.texture).contains("test/image has 2 layers: `textureArray` is for them, `texture` and `storage` are for one"))
      assert(refused(layered.view(layers = 1 to 1).storage).contains("test/image (mips 0..1, layers 1..1) has 2 mips: a shader writes one"))
      assert(refused(plain.view(mips = 0 to 0, layers = 0 to 0).storage).contains("is written by no shader: that needs `storage = true`"))
      if (!layered.isStorage(VulkanFormat.Rgba8Srgb)) {
        assert(refused(layered.view(mips = 0 to 0, layers = 0 to 0, format = VulkanFormat.Rgba8Srgb).storage).contains("as Rgba8Srgb is written by no shader"))
      }
      assert(layered.whole.textureArray == layered.whole.textureArray && layered.view(mips = 0 to 0, layers = 1 to 1).storage.index >= 0)
    }
    device.queue.flush().await()
  }

  cardTest("a table larger than the device allows is cut to its limits, and is made") { card =>
    withScope { scope =>
      val device = scope(new VulkanDevice(card.instance, VulkanNeeds(textures = Int.MaxValue), card))
      info(s"${device.table.size} slots")
      assert(device.table.size >= 100_000 && device.table.size < Int.MaxValue)
    }
  }

  private def picture(label: String)(using VulkanDevice): VulkanImage = new VulkanImage(VulkanImageInfo(label, VulkanFormat.Rgba8, 1, 1, storage = true))
}

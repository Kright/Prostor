package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.*
import org.lwjgl.vulkan.VK10.{VK_MAKE_API_VERSION, vkCmdFillBuffer, vkCmdUpdateBuffer}

/** The barriers of brackets as the validation layer sees them, through descriptors of their own. */
class VulkanBarrierSuite extends VulkanGlslSuite {
  private val before = "SYNC-HAZARD-"

  private def probeTest(name: String)(body: (VulkanBuffer[Int], BufferProbes) => VulkanDevice ?=> Unit): Unit = deviceTest(name) {
    assume(device.instance.layerVersion >= VK_MAKE_API_VERSION(0, 1, 4, 370), "an older layer misses hazards")
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/buffer", 16))
      body(buffer, BufferProbes(scope(VulkanProbe.reads(buffer)), scope(VulkanProbe.writes(buffer))))
    }
  }

  private def hazard(run: => Any): String = intercept[VulkanValidationException](run).getMessage.nn

  probeTest("in one list a write is read, read again, written after the reads and written again: silent") { (buffer, probes) =>
    for (_ <- 0 until 2) device.queue.run("test/list") { list =>
      list.writes(buffer).compute("write")(_ => probes.write.run(list))
      list.reads(buffer).compute("read")(_ => probes.read.run(list))
      list.reads(buffer).compute("read again")(_ => probes.read.run(list))
      list.writes(buffer).compute("write after reads")(_ => probes.write.run(list))
      list.writes(buffer).compute("write after a write")(_ => probes.write.run(list))
    }
    assert(read(buffer.slice(0, 1)) == Seq(77))
  }

  probeTest("without the declaration the layer names each of the three hazards") { (buffer, probes) =>
    def run(first: VulkanProbe, second: VulkanProbe): String = hazard(device.queue.run("test/undeclared") { list =>
      list.compute("first")(_ => first.run(list))
      list.compute("second")(_ => second.run(list))
    })
    assert(run(probes.write, probes.read).startsWith(s"${before}READ-AFTER-WRITE"))
    assert(run(probes.read, probes.write).startsWith(s"${before}WRITE-AFTER-READ"))
    assert(run(probes.write, probes.write).startsWith(s"${before}WRITE-AFTER-WRITE"))
  }

  probeTest("the first write of a list waits for the reads before it, which nobody declares: in this list and in the one before") { (buffer, probes) =>
    device.queue.run("test/reads")(list => list.compute("read")(_ => probes.read.run(list)))
    device.queue.run("test/both") { list =>
      list.compute("read")(_ => probes.read.run(list))
      list.writes(buffer).compute("write")(_ => probes.write.run(list))
    }
    device.queue.run("test/writes")(list => list.writes(buffer).compute("write")(_ => probes.write.run(list)))
    device.queue.run("test/reads")(list => list.compute("read")(_ => probes.read.run(list)))
  }

  probeTest("copies and reads for the CPU wait for brackets, and brackets for copies, with no word about what was copied") { (buffer, probes) =>
    withScope { scope =>
      val other = scope(new VulkanBuffer[Int]("test/other", 16))
      val otherRead = scope(VulkanProbe.reads(other))
      val readback = scope(new VulkanReadback("test/readback", buffer.all.bytes))
      device.uploads.write(other.all)(i => i)
      device.queue.run("test/copies") { list =>
        list.writes(buffer).compute("write")(_ => probes.write.run(list))
        list.read(buffer.all, readback)
        list.copy(buffer.slice(0, 1), other.slice(0, 1))
        list.writes(buffer).compute("write what a copy has read")(_ => probes.write.run(list))
        list.compute("read the copy")(_ => otherRead.run(list))
        list.copy(other.all, buffer.all)
        list.copy(other.all, buffer.all)
        list.writes(buffer).compute("write over the copy")(_ => probes.write.run(list))
        list.copy(buffer.slice(0, 4), buffer.slice(4, 4))
        list.compute("read the part")(_ => probes.read.run(list))
        list.writes(buffer).compute("write after an unknown read")(_ => probes.write.run(list))
      }
      assert(read(buffer.all) == Seq(77, 1, 2, 3, 77, 1, 2, 3) ++ (8 until 16))
      assert(ints(readback.await()).head == 77)
      device.uploads.write(buffer.all)(i => -i)
      device.queue.run("test/after an upload")(list => list.writes(buffer).compute("write")(_ => probes.write.run(list)))
    }
  }

  probeTest("commands of one's own wait and are waited for once the list is told of their buffer, and without a word the layer names the hazard") { (buffer, probes) =>
    withScope { scope =>
      val other = scope(new VulkanBuffer[Int]("test/other", 16))
      device.queue.run("test/own") { list =>
        list.writes(buffer).compute("write")(_ => probes.write.run(list))
        list.use(buffer, VulkanBufferUse.Clear)
        vkCmdFillBuffer(list.vk, buffer.handle, 0, buffer.all.bytes, 5)
        list.use(buffer, VulkanBufferUse.Clear)
        vkCmdUpdateBuffer(list.vk, buffer.handle, 4, Array(6))
        list.compute("read without a word")(_ => probes.read.run(list))
        list.use(buffer, VulkanBufferUse.CopySource)
        list.use(other, VulkanBufferUse.CopyDestination)
        list.copies.buffer(buffer.all.raw, 0, other.all.raw, 0, buffer.all.bytes)
        list.use(buffer, VulkanBufferUse.ComputeWrite)
        probes.write.run(list)
        list.reads(buffer).compute("read what a shader of one's own has written")(_ => probes.read.run(list))
      }
      assert(read(other.slice(0, 3)) == Seq(5, 6, 5) && read(buffer.slice(0, 2)) == Seq(77, 6))
      val untold = hazard(device.queue.run("test/untold") { list =>
        list.writes(buffer).compute("write")(_ => probes.write.run(list))
        vkCmdFillBuffer(list.vk, buffer.handle, 0, buffer.all.bytes, 5)
      })
      assert(untold.startsWith(s"${before}WRITE-AFTER-WRITE"))
    }
  }

  probeTest("a write waits for a read of another stage by itself, where no other barrier does") { (buffer, probes) =>
    withScope { scope =>
      val other = scope(new VulkanBuffer[Int]("test/other", 16))
      device.queue.run("test/by hand") { list =>
        def write(): Unit = {
          list.buffers.use(buffer, VulkanBufferUse.ComputeWrite)
          list.barriers.flush()
          probes.write.run(list)
        }

        write()
        list.buffers.use(buffer, VulkanBufferUse.CopySource)
        list.barriers.flush()
        list.copies.buffer(buffer.all.raw, 0, other.all.raw, 0, buffer.all.bytes)
        write()
      }
    }
  }

  deviceTest("a storage image is sampled after it is written, written after it is sampled and twice in a row, mip by mip: silent") {
    withScope { scope =>
      val image = scope(new VulkanImage(VulkanImageInfo("test/image", VulkanFormat.Rgba8, 8, 8, mipLevels = 3, storage = true)))
      val mips = Seq.tabulate(3)(mip => image.view(mips = mip to mip))
      val samples = mips.map(mip => scope(VulkanProbe.samples(mip)))
      val stores = mips.map(mip => scope(VulkanProbe.stores(mip)))
      for (_ <- 0 until 2) device.queue.run("test/mips") { list =>
        list.compute("sample all")(_ => samples.foreach(_.run(list)))
        for (mip <- 0 until 3) {
          list.writes(mips(mip)).compute(s"write $mip") { _ =>
            stores(mip).run(list)
            for (other <- 0 until 3) if (other != mip) samples(other).run(list)
          }
        }
        list.writes(mips(2)).compute("write 2 again")(_ => stores(2).run(list))
        list.writes(image.whole).writes(mips(0)).compute("write all")(_ => stores.foreach(_.run(list)))
        list.copy(mips(1), scope(new VulkanImage(VulkanImageInfo("test/copied", VulkanFormat.Rgba8, 4, 4))).whole)
        list.compute("sample all")(_ => samples.foreach(_.run(list)))
      }
      assert(hazard(device.queue.run("test/undeclared")(list => list.compute("store")(_ => stores(0).run(list)))).contains("VK_IMAGE_LAYOUT_GENERAL"))
      val twice = hazard(device.queue.run("test/one bracket") { list =>
        list.writes(mips(0)).compute("twice") { _ =>
          stores(0).run(list)
          stores(0).run(list)
        }
      })
      assert(twice.startsWith(s"${before}WRITE-AFTER-WRITE"))
    }
  }
}

private final case class BufferProbes(read: VulkanProbe, write: VulkanProbe)

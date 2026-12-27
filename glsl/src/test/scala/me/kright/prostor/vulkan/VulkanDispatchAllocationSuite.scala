package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.*

class VulkanDispatchAllocationSuite extends VulkanGlslSuite, VulkanAllocationTests {
  deviceTest("a list with two programs, three pushes with a handle and three dispatches allocates nothing once warm") {
    withScope { scope =>
      val sums = scope(new VulkanBuffer[Int]("test/sums", 4))
      val first = scope(computeProgram(pushing[SampledPush]("if (i == 0) push.sums.at[push.place] = push.value;")))
      val second = scope(computeProgram(pushing[CountPush]("if (i == 0) push.sums.at[3] = push.value;")))
      val sampler = device.samplers(VulkanSamplerInfo())

      requireQuiet(frame(first, second, sums, sampler, _))
    }
  }

  deviceTest("a list of four brackets with buffers, mips, transient memory and a copy, watched, allocates nothing once warm") {
    withScope { scope =>
      val numbers = scope(new VulkanBuffer[Int]("test/numbers", 64))
      val sums = scope(new VulkanBuffer[Int]("test/sums", 64))
      val image = scope(new VulkanImage(VulkanImageInfo("test/image", VulkanFormat.Rgba8, 4, 4, mipLevels = 2, storage = true)))
      val frame = BracketsFrame(
        adds = scope(computeProgram(pushing[AddPush](VulkanGlslSuite.add))),
        hops = scope(computeProgram(pushing[HopPush]("push.to.at[i] = push.hop.at[0].numbers.at[i];"))),
        stores = scope(computeProgram(pushing[StorePush]("if (i == 0) imageStore(storages[push.to], ivec2(0), vec4(push.from));"))),
        numbers = numbers,
        sums = sums,
        numbersHalf = numbers.slice(0, 32),
        sumsHalf = sums.slice(32, 32),
        first = image.view(mips = 0 to 0),
        second = image.view(mips = 1 to 1),
        watcher = new VulkanListWatcher {
          override def submitted(list: VulkanCommandList): Unit = ()

          override def givenUp(list: VulkanCommandList): Unit = ()
        })
      requireQuiet(bracketsFrame(frame, _))
    }
  }

  private def bracketsFrame(frame: BracketsFrame, i: Int)(using VulkanDevice): Unit = {
    import frame.*
    val ticket = device.queue.run("test/frame") { list =>
      list.watch(watcher)
      val values = list.write(64)(k => i + k)
      list.writes(numbers).compute("adds") { compute =>
        compute.bind(adds)
        compute.push(AddPush(values, numbers.output, count = 64, added = 1))
        compute.dispatch(1, 1, 1)
      }
      list.reads(numbers).writes(sums).compute("hops") { compute =>
        compute.bind(hops)
        compute.push(HopPush(list.write(Hop(numbers.address, GpuAddress(values.bits), first.texture)), sums.output))
        compute.dispatch(1, 1, 1)
      }
      list.copy(numbersHalf, sumsHalf)
      list.writes(first).compute("store") { compute =>
        compute.bind(stores)
        compute.push(StorePush(second.texture, first.storage))
        compute.dispatch(1, 1, 1)
      }
      list.writes(second).compute("store") { compute =>
        compute.bind(stores)
        compute.push(StorePush(first.texture, second.storage))
        compute.dispatch(1, 1, 1)
      }
    }
    ticket.await()
  }

  private def frame(first: VulkanProgram, second: VulkanProgram, sums: VulkanBuffer[Int], sampler: GpuSampler, i: Int)
                   (using VulkanDevice): Unit = {
    val ticket = device.queue.run("test/frame") { list =>
      list.writes(sums).compute("test") { commands =>
        commands.bind(first)
        commands.push(SampledPush(sums.output, sampler, place = 0, value = i, pad = Pad()))
        commands.dispatch(1, 1, 1)
        commands.push(SampledPush(sums.output, sampler, place = 1, value = -i, pad = Pad()))
        commands.dispatch(1, 1, 1)
        commands.bind(second)
        commands.push(CountPush(sums.output, value = i, pad = Pad()))
        commands.dispatch(1, 1, 1)
      }
    }
    ticket.await()
  }
}

private final case class BracketsFrame(adds: VulkanProgram, hops: VulkanProgram, stores: VulkanProgram,
                                       numbers: VulkanBuffer[Int], sums: VulkanBuffer[Int], numbersHalf: VulkanSlice[Int], sumsHalf: VulkanSlice[Int],
                                       first: VulkanImageView, second: VulkanImageView, watcher: VulkanListWatcher)

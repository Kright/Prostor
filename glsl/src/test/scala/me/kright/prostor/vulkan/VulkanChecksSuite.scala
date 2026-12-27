package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanGlslSuite.*
import me.kright.prostor.vulkan.VulkanTestData.*
import me.kright.prostor.vulkan.struct.*
import org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT
import org.lwjgl.vulkan.VK12.VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT

/** What a push is refused for. The validation layer says nothing in any of these cases. */
class VulkanChecksSuite extends VulkanGlslSuite {
  private val picture = VulkanImageInfo("test/image", VulkanFormat.Rgba8, 4, 4, mipLevels = 3, storage = true)

  /** @param push after what the test has done with a list of its own */
  private def refusalOf(program: VulkanProgram, before: VulkanCommandList => Any = _ => ())(push: VulkanComputeCommands => Unit)(using VulkanDevice): String = {
    intercept[IllegalStateException](device.queue.run("test/list") { list =>
      before(list)
      list.compute("bracket") { compute =>
        compute.bind(program)
        push(compute)
      }
    }).getMessage.nn
  }

  deviceTest("an output that is not among the writes, even one that is read or was written before") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[AddPush](add)))
      val Seq(a, b) = Seq("a", "b").map(name => scope(new VulkanBuffer[Int](s"test/$name", 8)))
      val expected = "test/program: AddPush.to is test/b, and the bracket \"bracket\" does not declare that it writes it: list.writes(buffer) goes before it"
      def push(compute: VulkanComputeCommands): Unit = compute.push(AddPush(a.address, b.output, 8, 1))
      assert(refusalOf(program)(push) == expected)
      assert(refusalOf(program, _.reads(b))(push) == expected)
      assert(refusalOf(program, list => list.writes(b).compute("before")(_ => ()))(push) == expected)
    }
  }

  deviceTest("an address of what the list has written, in any place of the buffer; reads, or writes, of this bracket allow it") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[AddPush](add)))
      val untyped = scope(computeProgram(pushing[UntypedPush]("if (i == 0) push.to.at[0] = int(push.data.x);")))
      val Seq(a, b) = Seq("a", "b").map(name => scope(new VulkanBuffer[Int](s"test/$name", 8)))
      def writeA(list: VulkanCommandList): Unit = list.writes(a).compute("before")(_ => ())
      val expected = "is test/a, which a bracket of this list has written, and the bracket \"bracket\" does not declare that it reads it: " +
        "list.reads(buffer) goes before it"

      def push(compute: VulkanComputeCommands): Unit = compute.push(AddPush(GpuAddress(a.address.bits + 28), b.output, 1, 1))
      assert(refusalOf(program, list => { writeA(list); list.writes(b) })(push) == s"test/program: AddPush.from $expected")
      assert(refusalOf(program, list => { writeA(list); list.reads(a).compute("reads")(_ => ()); list.writes(b) })(push) == s"test/program: AddPush.from $expected")
      assert(refusalOf(untyped, list => { writeA(list); list.writes(b) })(_.push(UntypedPush(GpuUntypedAddress(a.address.bits), b.output))) ==
        s"test/program: UntypedPush.data $expected")

      device.queue.run("test/allowed") { list =>
        writeA(list)
        for (declared <- Seq(list.reads(_: VulkanBuffer[Int]), list.writes(_: VulkanBuffer[Int]))) {
          declared(a).writes(b).compute("bracket") { compute =>
            compute.bind(program)
            push(compute)
          }
        }
      }
    }
  }

  deviceTest("a buffer and a view of the caller's own are let through until their owner is closed") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[PicturePush]("push.result.at[i] = 1;")))
      val owner = new VulkanTestResource("test/own") { made() }
      val image = scope(new VulkanImage(picture.copy(layers = 1)))
      val own = scope(new VulkanRawBuffer("test/own", 1024, VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT, VulkanMemory.Gpu))
      device.addresses.add(own.address, own.bytes, owner)
      owner.scope.onClose(device.addresses.remove(own.address))
      val texture = device.table.add(GpuHandleKind.Texture, image.view().handleAs(isArray = false), owner)
      val array = scope(new VulkanImage(picture.copy(label = "test/array", layers = 1))).whole.textureArray
      val sampler = device.samplers(VulkanSamplerInfo())
      def push(list: VulkanCommandList): Unit = list.writes(image.whole).compute("bracket") { compute =>
        compute.bind(program)
        compute.push(PicturePush(texture, array, sampler, sampler, GpuOutput(own.address), GpuAddress(own.address)))
        compute.dispatch(1, 1, 1)
      }

      device.queue.run("test/own")(push).await()
      owner.close()
      assert(intercept[IllegalStateException](device.queue.run("test/closed")(push)).getMessage.contains("test/own, which is closed"))
      device.queue.flush().await()
      assert(device.addresses.ownerOf(own.address) == null)
    }
  }

  deviceTest("a list given up leaves nothing to the next one recorded into the same object") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[AddPush](add)))
      val Seq(a, b) = Seq("a", "b").map(name => scope(new VulkanBuffer[Int](s"test/$name", 8)))
      val first = device.queue.begin("test/given up")
      first.writes(a).compute("before")(_ => ())
      first.writes(a).writes(b).writes(scope(new VulkanImage(picture)).whole)
      first.write(8)(i => i)
      first.close()

      val held = Iterator.continually(device.queue.begin("test/next")).tapEach(list => scope(list)).takeWhile(_ ne first).toSeq
      assert(held.forall(_.state == VulkanListState.Recording) && first.state == VulkanListState.Recording && first.transients.blockCount == 0)
      first.compute("reads a") { compute =>
        compute.bind(program)
        assert(intercept[IllegalStateException](compute.push(AddPush(a.address, b.output, 8, 1))).getMessage.contains("AddPush.to is test/b"))
      }
      first.writes(b).compute("reads a") { compute =>
        compute.bind(program)
        compute.push(AddPush(a.address, b.output, 8, 1))
      }
    }
  }

  deviceTest("a closed buffer, before it is freed and after it, and an address of nothing") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[AddPush](add)))
      val b = scope(new VulkanBuffer[Int]("test/b", 8))
      val closed = new VulkanBuffer[Int]("test/closed", 8)
      val address = closed.address
      def refused(from: GpuAddress[Int], to: GpuOutput[Int]): String = refusalOf(program, _.writes(b))(_.push(AddPush(from, to, 1, 1)))
      closed.close()
      assert(refused(address, b.output) == "test/program: AddPush.from is test/closed, which is closed")
      assert(refused(b.address, closed.output) == "test/program: AddPush.to is test/closed, which is closed")
      device.queue.flush().await()
      assert(device.lifetimes.waitingCount == 0)
      assert(refused(address, b.output) ==
        s"test/program: AddPush.from is the address 0x${address.bits.toHexString}, and no buffer is there: it is closed, or there was none")
      assert(refused(GpuAddress(0), b.output).startsWith("test/program: AddPush.from is the address 0x0, and no buffer is there"))
      assert(refused(GpuAddress(b.address.bits + 32), b.output).contains(s"is the address 0x${(b.address.bits + 32).toHexString}"))
    }
  }

  deviceTest("transient memory of another list, of an earlier life of this one, and as an output") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[AddPush](add)))
      val b = scope(new VulkanBuffer[Int]("test/b", 8))
      val other = device.queue.begin("test/other")
      val foreign = other.write(8)(i => i)
      assert(refusalOf(program, _.writes(b))(_.push(AddPush(foreign, b.output, 8, 1))) ==
        "test/program: AddPush.from is in the transient memory of the list \"test/other\", which is good in that list alone")

      other.writes(b).compute("own") { compute =>
        compute.bind(program)
        compute.push(AddPush(foreign, b.output, 8, 1))
        assert(intercept[IllegalStateException](compute.push(AddPush(foreign, GpuOutput(foreign.bits), 8, 1))).getMessage ==
          "test/program: AddPush.to is in transient memory, which shaders only read")
        assert(intercept[IllegalStateException](compute.push(AddPush(GpuAddress(foreign.bits + 32), b.output, 8, 1))).getMessage ==
          "test/program: AddPush.from is in transient memory that this list has not written")
      }
      other.close()
    }
  }

  deviceTest("a texture of what the bracket writes, by any view of it; a storage image that it does not write") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[StorePush]("if (i == 0) imageStore(storages[push.to], ivec2(0), vec4(push.from));")))
      val image = scope(new VulkanImage(picture))
      val mips = Seq.tabulate(3)(mip => image.view(mips = mip to mip))
      def push(from: Int, to: Int)(compute: VulkanComputeCommands): Unit = compute.push(StorePush(mips(from).texture, mips(to).storage))
      val (first, second) = ("test/image (mips 0..0, layers 0..0)", "test/image (mips 1..1, layers 0..0)")

      assert(refusalOf(program, _.writes(mips(1)))(push(from = 1, to = 1)) ==
        s"test/program: StorePush.from is ${mips(1).texture.index}, $second, and the bracket \"bracket\" writes into $second")
      assert(refusalOf(program, _.writes(mips(1)))(_.push(StorePush(image.whole.texture, mips(1).storage))) ==
        s"test/program: StorePush.from is ${image.whole.texture.index}, test/image, and the bracket \"bracket\" writes into $second")
      assert(refusalOf(program, _.writes(mips(1)))(push(from = 1, to = 0)).contains("StorePush.from"))
      assert(refusalOf(program, _.writes(mips(1)))(push(from = 2, to = 0)) ==
        s"test/program: StorePush.to is $first, and the bracket \"bracket\" does not declare that it writes it: list.writes(view) goes before it")
      device.queue.run("test/allowed") { list =>
        list.writes(image.view(mips = 1 to 2)).compute("bracket") { compute =>
          compute.bind(program)
          push(from = 0, to = 2)(compute)
        }
      }
    }
  }

  deviceTest("under validation the same behind transient memory, through structures that refer to each other") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[HopPush]("if (i == 0) push.to.at[0] = push.hop.at[0].next.at[1].numbers.at[0];")))
      val b = scope(new VulkanBuffer[Int]("test/b", 8))
      val written = scope(new VulkanBuffer[Int]("test/written", 8))
      val image = scope(new VulkanImage(picture))
      def refused(hops: VulkanCommandList => GpuAddress[Hop]): String = intercept[IllegalStateException](device.queue.run("test/list") { list =>
        list.writes(written).compute("before")(_ => ())
        list.writes(b).writes(image.whole).compute("bracket") { compute =>
          compute.bind(program)
          compute.push(HopPush(hops(list), b.output))
        }
      }).getMessage.nn
      val numbers = scope(new VulkanBuffer[Int]("test/numbers", 8))
      val other = scope(new VulkanImage(picture.copy(label = "test/other")))
      def end(list: VulkanCommandList, last: Hop): GpuAddress[Hop] = {
        val self = list.transients.blockCount
        list.write(Hop(numbers.address, list.write(2)(i => if (i == 0) Hop(numbers.address, first(list, self), other.whole.texture) else last), other.whole.texture))
      }
      def first(list: VulkanCommandList, block: Int): GpuAddress[Hop] = GpuAddress(list.transients.addressOf(block))

      assert(refused(list => end(list, Hop(written.address, first(list, 0), other.whole.texture))).startsWith(
        "test/program: Hop.numbers is test/written, which a bracket of this list has written"))
      assert(refused(list => end(list, Hop(numbers.address, first(list, 0), image.whole.texture))) ==
        s"test/program: Hop.picture is ${image.whole.texture.index}, test/image, and the bracket \"bracket\" writes into test/image")
      assert(refused(list => end(list, Hop(numbers.address, GpuAddress(8), other.whole.texture))).startsWith("test/program: Hop.next is the address 0x8"))
    }
  }

  deviceTest("declarations and commands in a wrong place, by the names of the list and of the bracket") {
    withScope { scope =>
      val a = scope(new VulkanBuffer[Int]("test/a", 8))
      val image = scope(new VulkanImage(picture))
      val plain = scope(new VulkanImage(picture.copy(label = "test/plain", storage = false)))
      val readback = scope(new VulkanReadback("test/readback", a.all.bytes))
      val program = scope(computeProgram(pushing[AddPush](add)))
      val closed = new VulkanBuffer[Int]("test/closed", 8)
      closed.close()
      val list = device.queue.begin("test/list")
      def refused(use: => Any): String = intercept[IllegalStateException](use).getMessage.nn
      assert(refused(list.reads(closed)) == "the list \"test/list\" uses test/closed, which is closed")
      assert(refused(list.writes(closed)) == "the list \"test/list\" uses test/closed, which is closed")
      assert(intercept[IllegalArgumentException](list.writes(plain.whole)).getMessage == "test/plain is written by a bracket and was made without `storage = true`")

      var kept: VulkanComputeCommands | Null = null
      list.compute("open") { compute =>
        kept = compute
        for (use <- Seq[() => Any](() => list.reads(a), () => list.writes(a), () => list.writes(image.whole), () => list.compute("inner")(_ => ()),
          () => list.copy(a.slice(0, 4), a.slice(4, 4)), () => list.read(a.all, readback), () => list.use(image.whole, VulkanImageUse.Sampled), () => list.use(a, VulkanBufferUse.CopySource),
          () => list.copy(image.whole, plain.whole), () => list.end())) {
          assert(refused(use()) == "the list \"test/list\": inside the bracket \"open\" only its own commands are recorded, all else goes before it or after it")
        }
      }
      assert(refused(kept.nn.bind(program)) == "the list \"test/list\": test/program is bound after the end of the bracket")
      list.writes(a)
      assert(refused(list.end()) == "the list \"test/list\" ends, and the bracket its last `reads` and `writes` are for never came")
      list.close()
    }
  }
}

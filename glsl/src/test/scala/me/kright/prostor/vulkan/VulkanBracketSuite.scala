package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanGlslSuite.*
import me.kright.prostor.vulkan.VulkanTestData.*
import me.kright.prostor.vulkan.struct.*
import org.lwjgl.vulkan.VK10.{vkCmdDispatch, vkCmdPushConstants}

import java.lang.foreign.ValueLayout

/** What dispatches make of buffers and images when each bracket needs what the one before it has written. */
class VulkanBracketSuite extends VulkanGlslSuite {
  private val count = 100_000

  deviceTest("two buffers are written out of each other again and again in one list, then one out of itself") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[AddPush](add)))
      val a = scope(new VulkanBuffer[Int]("test/a", count))
      val b = scope(new VulkanBuffer[Int]("test/b", count))
      val early = scope(new VulkanReadback("test/early", a.all.bytes))
      device.uploads.write(a.all)(i => i)
      device.queue.run("test/rounds") { list =>
        def bracket(from: VulkanBuffer[Int], to: VulkanBuffer[Int], added: Int): Unit = list.reads(from).writes(to).compute("add") { compute =>
          compute.bind(program)
          compute.push(AddPush(from.address, to.output, count, added))
          compute.dispatch(groups(count), 1, 1)
        }

        for (_ <- 0 until 20) {
          bracket(from = a, to = b, added = 1)
          bracket(from = b, to = a, added = 2)
        }
        list.read(a.all, early)
        for (_ <- 0 until 20) bracket(from = a, to = a, added = -1)
      }
      assert(ints(early.await()) == Seq.tabulate(count)(_ + 60))
      assert(read(a.all) == Seq.tabulate(count)(_ + 40) && read(b.all) == Seq.tabulate(count)(_ + 58))
    }
  }

  deviceTest("copies between brackets, from what one has written and into what the next reads or writes") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[AddPush](add)))
      val a = scope(new VulkanBuffer[Int]("test/a", count))
      val b = scope(new VulkanBuffer[Int]("test/b", count))
      device.uploads.write(a.all)(i => i)
      device.queue.run("test/copies") { list =>
        for (_ <- 0 until 10) {
          list.writes(a).compute("in place") { compute =>
            compute.bind(program)
            compute.push(AddPush(a.address, a.output, count, added = 1))
            compute.dispatch(groups(count), 1, 1)
          }
          list.copy(a.all, b.all)
          list.writes(a).compute("undeclared: b was copied into") { compute =>
            compute.bind(program)
            compute.push(AddPush(b.address, a.output, count, added = 2))
            compute.dispatch(groups(count), 1, 1)
          }
          list.copy(a.slice(0, count / 2), a.slice(count / 2, count / 2))
        }
      }
      val expected = Iterator.iterate(Seq.tabulate(count)(i => i)) { before =>
        val half = before.take(count / 2).map(_ + 3)
        half ++ half
      }.drop(10).next()
      assert(read(a.all) == expected)
    }
  }

  deviceTest("each mip is made of the last one, in two layers; those the bracket does not write are read without a word") {
    withScope { scope =>
      val size = 64
      val image = scope(new VulkanImage(VulkanImageInfo("test/chain", VulkanFormat.R32Float, size, size, mipLevels = 7, layers = 2, storage = true)))
      val program = scope(computeProgram(pushing[StorePush](
        functions = "#extension GL_EXT_samplerless_texture_functions : require",
        main =
          """ivec2 size = imageSize(storages[push.to]);
            |  if (i >= size.x * size.y) return;
            |  ivec2 at = ivec2(i % size.x, i / size.x);
            |  float sum = 0.0;
            |  for (int c = 0; c < 4; c++) sum += texelFetch(textures[push.from], at * 2 + ivec2(c % 2, c / 2), 0).x;
            |  imageStore(storages[push.to], at, vec4(sum));""".stripMargin)))
      val texels = Seq.tabulate(2)(layer => Seq.tabulate(size * size)(i => (i % 7 + layer).toFloat))
      for (layer <- 0 until 2) device.uploads.writeImage(image, layer = layer) { segment =>
        for (i <- 0 until size * size) segment.setAtIndex(ValueLayout.JAVA_FLOAT, i, texels(layer)(i))
      }
      device.queue.run("test/chain") { list =>
        for (mip <- 1 until 7) {
          list.writes(image.view(mips = mip to mip)).compute(s"mip $mip") { compute =>
            compute.bind(program)
            for (layer <- 0 until 2) {
              val (from, to) = (image.view(mip - 1 to mip - 1, layer to layer), image.view(mip to mip, layer to layer))
              compute.push(StorePush(from.texture, to.storage))
              compute.dispatch(groups(to.width * to.height), 1, 1)
            }
          }
        }
      }
      for (layer <- 0 until 2) {
        val top = java.nio.ByteBuffer.wrap(VulkanTestPictures.read(image.view(6 to 6, layer to layer))).order(java.nio.ByteOrder.LITTLE_ENDIAN).getFloat
        assert(top == texels(layer).sum)
      }
    }
  }

  deviceTest("a list after another one reads what it has written with no declaration, whoever recorded first") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[AddPush](add)))
      val Seq(a, b, c) = Seq("a", "b", "c").map(name => scope(new VulkanBuffer[Int](s"test/$name", count)))
      device.uploads.write(a.all)(i => i)
      def adding(from: VulkanBuffer[Int], to: VulkanBuffer[Int]): VulkanCommandList = device.queue.record("test/add") { list =>
        list.writes(to).compute("add") { compute =>
          compute.bind(program)
          compute.push(AddPush(from.address, to.output, count, added = 1))
          compute.dispatch(groups(count), 1, 1)
        }
      }
      val second = adding(b, c)
      val first = adding(a, b)
      val third = adding(c, b)
      device.queue.submit(first, second, third)
      assert(read(c.all) == Seq.tabulate(count)(_ + 2) && read(b.all) == Seq.tabulate(count)(_ + 3))
    }
  }

  deviceTest("the row of a bracket has its label, its kind and its times; a body that throws closes the bracket, and the list goes on") {
    withScope { scope =>
      val buffer = scope(new VulkanBuffer[Int]("test/a", 4))
      val list = device.queue.record("test/rows") { list =>
        intercept[IllegalStateException](list.writes(buffer).compute("broken")(_ => throw new IllegalStateException("broken")))
        assert(list.bracket == null)
        list.scope("outer")(list.compute("inner")(_ => assert(list.bracket.nn == "inner")))
      }
      device.queue.submit(list).await()
      val record = list.record
      assert(Seq.tabulate(record.rowCount)(i => (record.kindOf(i), record.labelOf(i), record.parentOf(i))) == Seq(
        (VulkanRowKind.Compute, "broken", -1), (VulkanRowKind.Scope, "outer", -1), (VulkanRowKind.Compute, "inner", 1)))
      assert(record.cpuNsOf(2) >= 0 && (record.gpuNsOf(2) >= 0 || !device.has(VulkanFeature.Timestamps)))
    }
  }

  deviceTest("a write read by the next bracket with no declaration is refused by us, and the layer has nothing to say about it") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[AddPush](add)))
      val Seq(a, b, c) = Seq("a", "b", "c").map(name => scope(new VulkanBuffer[Int](s"test/$name", count)))
      device.uploads.write(a.all)(i => i)
      def run(second: (VulkanCommandList, VulkanComputeCommands) => Unit): Unit = device.queue.run("test/undeclared") { list =>
        list.writes(b).compute("first") { compute =>
          compute.bind(program)
          compute.push(AddPush(a.address, b.output, count, added = 1))
          compute.dispatch(groups(count), 1, 1)
        }
        list.writes(c).compute("second") { compute =>
          compute.bind(program)
          second(list, compute)
        }
      }

      val refused = intercept[IllegalStateException](run((_, compute) => compute.push(AddPush(b.address, c.output, count, added = 1))))
      assert(refused.getMessage == "test/program: AddPush.from is test/b, which a bracket of this list has written, " +
        "and the bracket \"second\" does not declare that it reads it: list.reads(buffer) goes before it")

      run { (list, compute) =>
        val numbers = Array((b.address.bits & 0xffffffffL).toInt, (b.address.bits >>> 32).toInt,
          (c.output.bits & 0xffffffffL).toInt, (c.output.bits >>> 32).toInt, count, 1)
        vkCmdPushConstants(compute.vk, list.device.table.pipelineLayout, VulkanTable.pushStages, 0, numbers)
        vkCmdDispatch(compute.vk, groups(count), 1, 1)
      }
      device.queue.flush().await()
    }
  }
}

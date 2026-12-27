package me.kright.prostor.vulkan

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.VulkanTestObserver.{during, usesOf}
import me.kright.prostor.vulkan.struct.*

import java.lang.foreign.MemorySegment
import scala.collection.immutable.ArraySeq

class VulkanRowUsesSuite extends VulkanDrawSuite {
  /** the uses of a list that is submitted under an observer */
  private def recorded(observer: VulkanTestObserver = new VulkanTestObserver)(body: VulkanCommandList => Unit)(using VulkanDevice): Seq[String] = during(observer) {
    var uses = Seq.empty[String]
    device.queue.run("test/list") { list =>
      body(list)
      uses = usesOf(list.record)
    }.await()
    uses
  }

  private def buffers(scope: CloseableScope, names: String*)(using VulkanDevice): Seq[VulkanBuffer[Int]] =
    names.map(name => scope(new VulkanBuffer[Int](s"test/$name", 8)))

  deviceTest("a pass: what is cleared, continued and resolved, wholly or in a rectangle, and what its pushes and calls read") {
    withScope { scope =>
      val color = target(scope, "test/color", samples = 4)
      val depth = target(scope, "test/depth", VulkanFormat.D32Float, samples = 4)
      val mean = target(scope, "test/mean")
      val picture = target(scope, "test/picture", mips = 2)
      device.queue.run("test/fill")(_.render(passInto("fill", picture.view(mips = 1 to 1)))(_ => ()))
      val indices = scope(new VulkanIndexBuffer("test/indices", VulkanIndexType.UInt16, 3))
      device.uploads.write(indices.all)(i => i)
      val sampling = scope(cornersProgram[TexturePush](color = "result = textureLod(sampler2D(textures[push.picture], samplers[push.near]), vec2(0.5), 0.0);"))
      val corners = scope(new VulkanBuffer[DrawCorner]("test/corners", 6))
      val pass = new VulkanRenderPass("pass", ArraySeq(VulkanAttachment(color.whole, black, resolve = VulkanResolve.Average(mean.whole))),
        VulkanAttachment(depth.whole, VulkanLoad.Keep))
      device.queue.run("test/depth")(_.render(new VulkanRenderPass("depth", ArraySeq.empty, VulkanAttachment(depth.whole, far)))(_ => ()))
      val seen = picture.view(mips = 1 to 1)

      val uses = recorded() { list =>
        list.render(pass) { render =>
          for (_ <- 0 until 3) {
            render.bind(sampling.pipeline(opaque, pass))
            render.push(TexturePush(corners.address, seen.texture, device.samplers(VulkanSamplerInfo())))
            render.indices(indices.all)
            render.drawIndexed(3)
          }
        }
        assert(list.record.trianglesOf(0) == 3 && list.record.drawsOf(0) == 3)
        list.render(pass, 0, 0, 8, 8)(_ => ())
      }
      val attachments = Seq("Resolves test/mean", "Continues test/depth")
      assert(uses == ("Draws test/color" +: attachments :+ s"Samples $seen" :+ "Reads test/corners" :+ "Reads test/indices").map("pass: " + _) ++
        ("Continues test/color" +: attachments).map("pass: " + _))
    }
  }

  deviceTest("a compute: what is declared, what is pushed without a word, and what stands behind transient memory") {
    withScope { scope =>
      val program = scope(computeProgram(pushing[HopPush]("if (i == 0) push.to.at[0] = push.hop.at[0].numbers.at[0];")))
      val stores = scope(computeProgram(pushing[StorePush]("if (i == 0) imageStore(storages[push.to], ivec2(0), vec4(1.0));")))
      val image = scope(new VulkanImage(VulkanImageInfo("test/image", VulkanFormat.Rgba8, 4, 4, mipLevels = 2, storage = true)))
      val picture = target(scope, "test/picture")
      device.queue.run("test/fill")(_.render(passInto("fill", picture.whole))(_ => ()))
      val Seq(numbers, result, written) = buffers(scope, "numbers", "result", "written")
      val mip = image.view(mips = 1 to 1)

      val uses = recorded() { list =>
        list.writes(written).compute("before")(_ => ())
        val ones = list.write(4)(_ => 1)
        val last = list.write(Hop(written.address, GpuAddress(ones.bits), picture.whole.texture))
        list.reads(written).writes(result).writes(mip).compute("compute") { compute =>
          compute.bind(program)
          compute.push(HopPush(list.write(Hop(numbers.address, last, picture.whole.texture)), result.output))
          compute.dispatch(1, 1, 1)
          compute.bind(stores)
          compute.push(StorePush(picture.whole.texture, mip.storage))
          compute.dispatch(1, 1, 1)
        }
      }
      assert(uses == Seq("before: Writes test/written", "compute: Reads test/written", "compute: Writes test/result", s"compute: Writes $mip",
        "compute: Samples test/picture", "compute: Reads test/numbers"))
    }
  }

  deviceTest("copies, a read, zeros for draws, uploads and commands of one's own in a scope") {
    withScope { scope =>
      val Seq(a, b) = buffers(scope, "a", "b")
      val Seq(from, to) = Seq("from", "to").map(name => target(scope, s"test/$name"))
      val readback = scope(new VulkanReadback("test/readback", a.all.bytes))
      val draws = scope(new VulkanBuffer[DrawIndexed]("test/draws", 4))
      device.queue.run("test/fill")(_.render(passInto("fill", from.whole))(_ => ()))
      val heard = new VulkanTestObserver
      val uses = recorded(heard) { list =>
        list.copy(a.all, b.all)
        list.copy(MemorySegment.ofArray(Array(1, 2)), b, first = 3)
        list.copy(from.whole, to.whole)
        list.blit(from.whole, to.whole)
        list.read(b.all, readback)
        list.clearDraws(draws.all, a.slice(0, 1))
        list.scope("outer") {
          list.scope("own") {
            list.use(from.whole, VulkanImageUse.CopySource)
            list.use(to.whole, VulkanImageUse.CopyDestination)
            list.use(a, VulkanBufferUse.CopySource)
            list.use(b, VulkanBufferUse.Clear)
            list.use(a, VulkanBufferUse.DrawRead)
            list.use(b, VulkanBufferUse.ComputeWrite)
          }
          list.scope("empty")(())
        }
      }
      val images = Seq("test/to: CopiesFrom test/from", "test/to: CopiesInto test/to")
      val zeros = Seq("test/draws: CopiesInto test/draws").filter(_ => !device.indirectDraws.isCounted(draws))
      assert(uses == Seq("test/b: CopiesFrom test/a", "test/b: CopiesInto test/b", "test/b: CopiesInto test/b") ++ images ++ images ++
        Seq("test/readback: CopiesFrom test/b", "test/readback: CopiesInto test/readback") ++ zeros ++
        Seq("test/draws: CopiesInto test/a", "own: CopiesFrom test/from", "own: CopiesInto test/to", "own: CopiesFrom test/a", "own: CopiesInto test/b", "own: Reads test/a", "own: Writes test/b"))
      assert(heard.labels == Seq("test/b", "test/b", "test/to", "test/to", "test/readback", "test/draws", "own"))
    }
  }

  deviceTest("a frame has the uses of its uploads and of all its lists by the rows of their own; a frame of nobody's has none") {
    withScope { scope =>
      val frames = scope(new VulkanFrames(inFlight = 1, kept = 2))
      val Seq(a, b, c) = buffers(scope, "a", "b", "c")
      def frame(): Unit = {
        for (_ <- 0 until 3) device.uploads.write(a.all)(i => i)
        device.queue.run("first")(list => list.scope("scope")(list.copy(a.all, b.all)))
        frames.frame(_.copy(b.all, c.all)).await()
      }
      assert(frames.history.openNumber == 1)
      during(new VulkanTestObserver)(frame())
      assert(frames.history.openNumber == 2 && frames.history.completed.nn.number == 1)
      val watched = frames.history.completed.nn.record
      assert(usesOf(watched) == Seq("uploads: CopiesInto test/a", "test/b: CopiesFrom test/a", "test/b: CopiesInto test/b", "test/c: CopiesFrom test/b", "test/c: CopiesInto test/c"))
      frame()
      assert(frames.history.completed.nn.record.uses.length == 0)
      frame()
      frame()
      assert(watched.uses.length == 0)
    }
  }

  deviceTest("an observer adds commands right after a row, sees the images as the row has left them, and hears nothing of its own") {
    withScope { scope =>
      val shown = target(scope, "test/shown")
      val Seq(first, second) = Seq("first", "second").map(name => target(scope, s"test/$name"))
      val observer = new VulkanTestObserver((list, label) => {
        if (label == "red") list.blit(shown.whole, first.whole)
        if (label == "green") list.blit(shown.whole, second.whole)
      })
      val uses = recorded(observer) { list =>
        list.scope("both") {
          list.render(passInto("red", shown.whole, VulkanLoad.Clear(1f, 0f, 0f, 1f)))(_ => ())
          list.render(passInto("green", shown.whole, VulkanLoad.Clear(0f, 1f, 0f, 1f)))(_ => ())
        }
      }
      assert(observer.labels == Seq("red", "green"))
      assert(uses == Seq("red: Draws test/shown", "green: Draws test/shown"))
      assert(VulkanTestPixels.of(first.whole).rgba(3, 3) == bytes(red) && VulkanTestPixels.of(second.whole).rgba(3, 3) == bytes(green))
    }
  }

  cardTest("without validation a program may do under an observer what it may without one, and transient memory is followed as well") { card =>
    withScope { scope =>
      val instance = scope(new VulkanInstance("test/plain", VulkanValidation.Off))
      given VulkanDevice = scope(new VulkanDevice(instance, on = instance.devices.find(_.uuid.equals(card.uuid)).get))
      val program = scope(computeProgram(pushing[HopPush]("if (i == 0) push.to.at[0] = 1;")))
      val picture = target(scope, "test/picture")
      val Seq(numbers, result) = buffers(scope, "numbers", "result")
      def undeclared(list: VulkanCommandList): Unit = {
        list.writes(numbers).compute("before")(_ => ())
        list.writes(result).compute("compute") { compute =>
          compute.bind(program)
          compute.push(HopPush(list.write(Hop(numbers.address, GpuAddress(0), picture.whole.texture)), result.output))
          compute.dispatch(1, 1, 1)
        }
      }
      device.queue.run("test/unobserved")(undeclared)
      assert(recorded()(undeclared) == Seq("before: Writes test/numbers", "compute: Writes test/result", "compute: Samples test/picture"))
      device.queue.flush().await()
    }
  }

}

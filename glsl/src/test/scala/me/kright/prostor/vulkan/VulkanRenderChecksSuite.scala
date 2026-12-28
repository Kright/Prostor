package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.*

import java.util.concurrent.{ConcurrentLinkedQueue, CountDownLatch}
import scala.collection.immutable.ArraySeq
import scala.util.{Failure, Try}

/** What passes, pipelines and draws are refused for. */
class VulkanRenderChecksSuite extends VulkanDrawSuite {
  private def refused(use: => Any): String = intercept[IllegalArgumentException](use).getMessage.nn.stripPrefix("requirement failed: ")

  private def outOfPlace(use: => Any): String = intercept[IllegalStateException](use).getMessage.nn

  deviceTest("a pass of images that do not go together") {
    withScope { scope =>
      val color = target(scope, "test/color")
      val large = target(scope, "test/large", size = 32)
      val layered = target(scope, "test/layered", layers = 2)
      val mips = target(scope, "test/mips", mips = 2)
      val depth = target(scope, "test/depth", VulkanFormat.D32Float)
      val plain = scope(new VulkanImage(VulkanImageInfo("test/plain", VulkanFormat.Rgba8, 16, 16)))
      val many = target(scope, "test/many", samples = 4)
      def colors(views: VulkanImageView*): ArraySeq[VulkanAttachment] = views.map(VulkanAttachment(_, black)).to(ArraySeq)
      def pass(colors: ArraySeq[VulkanAttachment], depth: VulkanAttachment | Null = null): VulkanRenderPass = new VulkanRenderPass("pass", colors, depth)

      assert(refused(pass(ArraySeq.empty)) == "the pass \"pass\" has nothing to draw into")
      assert(refused(pass(colors(plain.whole))) == "the pass \"pass\" draws into test/plain, which was made without `target = true`")
      assert(refused(pass(colors(mips.whole))) == "the pass \"pass\" draws into test/mips of 2 mips: it takes one, `view(mips = 0 to 0)`")
      assert(refused(pass(colors(color.whole, large.whole))) ==
        "the pass \"pass\" draws into test/color of 16x16x1 and into test/large of 32x32x1: their sizes and layers must be equal")
      assert(refused(pass(colors(color.whole), VulkanAttachment(target(scope, "test/deep", VulkanFormat.D32Float, layers = 2).whole, far))) ==
        "the pass \"pass\" draws into test/color of 16x16x1 and into test/deep of 16x16x2: their sizes and layers must be equal")
      assert(refused(pass(colors(color.whole, many.whole))) ==
        "the pass \"pass\" draws into test/color of 1 samples and into test/many of 4: they must be equal")
      assert(refused(pass(colors(layered.whole, layered.view()))) == "the pass \"pass\" writes twice into test/layered")
      assert(refused(pass(ArraySeq(VulkanAttachment(depth.whole, far)))) == "the pass \"pass\" has test/depth of D32Float among its colours, it goes into `depth`")
      assert(refused(pass(ArraySeq.empty, VulkanAttachment(color.whole, black))) == "the pass \"pass\" has test/color of Rgba8 for its depth")
      assert(refused(pass(ArraySeq(VulkanAttachment(color.whole, far)))) ==
        "the pass \"pass\" clears test/color as a depth, VulkanLoad.Clear is for a colour")
      assert(refused(pass(ArraySeq.empty, VulkanAttachment(depth.whole, black))) ==
        "the pass \"pass\" clears test/depth as a colour, VulkanLoad.ClearDepth is for a depth")
    }
  }

  deviceTest("a resolve of another kind, format or number of samples") {
    withScope { scope =>
      val color = target(scope, "test/color", samples = 4)
      val depth = target(scope, "test/depth", VulkanFormat.D32Float, samples = 4)
      val one = target(scope, "test/one")
      val other = target(scope, "test/other", VulkanFormat.Rgba16Float)
      val oneDepth = target(scope, "test/one depth", VulkanFormat.D32Float)
      def ofColor(view: VulkanImageView, resolve: VulkanResolve): VulkanRenderPass =
        new VulkanRenderPass("pass", ArraySeq(VulkanAttachment(view, black, resolve = resolve)))
      def ofDepth(resolve: VulkanResolve): VulkanRenderPass =
        new VulkanRenderPass("pass", ArraySeq.empty, VulkanAttachment(depth.whole, far, resolve = resolve))

      assert(refused(ofColor(color.whole, VulkanResolve.Sample0(one.whole))) ==
        "the pass \"pass\" resolves test/color by Sample0(test/one), VulkanResolve.Average is for a colour")
      assert(refused(ofDepth(VulkanResolve.Average(oneDepth.whole))) ==
        "the pass \"pass\" takes the average of test/depth, a depth is resolved by Sample0, Min or Max")
      assert(refused(ofColor(color.whole, VulkanResolve.Average(other.whole))) ==
        "the pass \"pass\" resolves test/color, Rgba8 of 4 samples, into test/other, Rgba16Float of 1: many samples go into one of the same format")
      assert(refused(ofColor(one.whole, VulkanResolve.Average(target(scope, "test/two").whole))).endsWith("many samples go into one of the same format"))
      assert(refused(ofColor(color.whole, VulkanResolve.Average(target(scope, "test/many", samples = 4).whole))).endsWith("many samples go into one of the same format"))
      assert(refused(ofColor(color.whole, VulkanResolve.Average(target(scope, "test/large", size = 32).whole))) ==
        "the pass \"pass\" draws into test/color of 16x16x1 and into test/large of 32x32x1: their sizes and layers must be equal")
    }
  }

  cardTest("what the device lacks, by its name: Min and Max of a depth, the clamp of a depth, a blend; more layers or colours than it has") { card =>
    withScope { scope =>
      val lacking = VulkanNeeds(without = Set(VulkanFeature.DepthResolveMinMax, VulkanFeature.DepthClamp, VulkanFeature.DualSourceBlend))
      given device: VulkanDevice = scope(new VulkanDevice(card.instance, lacking, card))
      val depth = target(scope, "test/depth", VulkanFormat.D32Float, samples = 4)
      val one = target(scope, "test/one", VulkanFormat.D32Float)
      def lacks(use: => Any): String = intercept[VulkanException](use).getMessage.nn

      for (way <- Seq(VulkanResolve.Min(one.whole), VulkanResolve.Max(one.whole))) {
        assert(lacks(new VulkanRenderPass("pass", ArraySeq.empty, VulkanAttachment(depth.whole, far, resolve = way))) ==
          s"the pass \"pass\": $card resolves test/depth by Sample0 only, ask device.has(VulkanFeature.DepthResolveMinMax) first")
      }
      val program = scope(cornersProgram[CornersPush]())
      assert(lacks(program.pipeline(VulkanPipelineState(depthClamp = true), VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8)))) ==
        s"test/corners: $card has no `depthClamp`, ask device.has(VulkanFeature.DepthClamp) first")
      assert(lacks(program.pipeline(VulkanPipelineState(blend = VulkanBlend.PremultipliedByChannel), VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8)))) ==
        s"test/corners: $card has no `dualSrcBlend`, ask device.has(VulkanFeature.DualSourceBlend) first")
      assert(lacks(program.pipeline(VulkanPipelineState(blend = VulkanBlend.Add), VulkanTargetFormats(ArraySeq(VulkanFormat.Bc7)))) ==
        s"test/corners: $card does not draw into images of Bc7")

      val layers = card.maxPassLayers + 1
      val deep = target(scope, "test/deep", layers = layers)
      assert(lacks(passInto("pass", deep.whole)) ==
        s"the pass \"pass\": 1 colours of $layers layers, and $card draws into ${card.maxPassColors} of ${card.maxPassLayers} at most")
      val wide = target(scope, "test/wide", layers = card.maxPassColors + 1)
      val colors = ArraySeq.tabulate(card.maxPassColors + 1)(layer => VulkanAttachment(wide.view(layers = layer to layer), black))
      assert(lacks(new VulkanRenderPass("pass", colors)).startsWith(s"the pass \"pass\": ${colors.length} colours of 1 layers"))
    }
  }

  cardTest("a pipeline for formats alone that the device has no pass into") { card =>
    withScope { scope =>
      given device: VulkanDevice = scope(new VulkanDevice(card.instance, on = card))
      val program = scope(cornersProgram[CornersPush]())
      def lacks(formats: VulkanTargetFormats): String = intercept[VulkanException](program.pipeline(opaque, formats)).getMessage.nn
      val one = VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8))

      assert(lacks(one.copy(samples = 64)).startsWith(s"test/corners: 64 samples, and $card draws with 1, "))
      assert(lacks(one.copy(layers = 33)).startsWith(s"test/corners: 1 colours of 33 layers, and $card draws into "))
      assert(lacks(one.copy(colors = ArraySeq.fill(card.maxPassColors + 1)(VulkanFormat.Rgba8))).startsWith(s"test/corners: ${card.maxPassColors + 1} colours of 1 layers"))
      assert(lacks(one.copy(colors = ArraySeq(VulkanFormat.Bc7Srgb))) == s"test/corners: $card does not draw into images of Bc7Srgb")
    }
  }

  deviceTest("a fragment shader that leaves a colour of the pass unwritten, whole or in part, or writes one the pass has not") {
    withScope { scope =>
      def why(header: String, body: String, colors: VulkanFormat*): String = {
        val program = scope(cornersProgram[CornersPush](color = body, header = header))
        val depth = if (colors.isEmpty) VulkanFormat.D32Float else null
        try {
          program.pipeline(opaque, VulkanTargetFormats(colors.to(ArraySeq), depth))
          "it fits"
        } catch {
          case e: IllegalArgumentException => e.getMessage.nn.stripPrefix("test/corners: corners.frag: ")
        }
      }
      import VulkanFormat.{B10G11R11Float, R8, Rgba8}
      val two = "layout(location = 0) out vec4 result; layout(location = 1) out vec4 second;"

      assert(why("", "", Rgba8) == "the colour 0 of the pass is Rgba8, and the shader writes nothing there: it needs `layout(location = 0) out vec4`")
      assert(why("layout(location = 0) out vec4 result;", "result = color;", Rgba8, R8) ==
        "the colour 1 of the pass is R8, and the shader writes nothing there: it needs `layout(location = 1) out float`")
      assert(why("layout(location = 0) out ivec4 result;", "result = ivec4(1);", Rgba8).contains("writes `ivec4` there"))
      assert(why("layout(location = 0) out vec3 result;", "result = color.rgb;", Rgba8).contains("writes `vec3` there"))
      assert(why(two, "result = color; second = color;", Rgba8) == "writes a colour at the location 1, and the pass has 1: Rgba8")
      assert(why(two, "result = color; second = color;") == "writes a colour at the location 0, and the pass has none")

      assert(why(two, "result = color; second = color;", Rgba8, R8) == "it fits")
      assert(why("layout(location = 0) out vec3 result;", "result = color.rgb;", B10G11R11Float) == "it fits")
      assert(why("layout(location = 0) out vec4 results[2];", "results[0] = color; results[1] = color;", Rgba8, Rgba8) == "it fits")
      assert(why("layout(location = 0) out vec3 result; layout(location = 0, component = 3) out float cover;", "result = color.rgb; cover = 1.0;", Rgba8) == "it fits")
      assert(why("", "gl_FragDepth = 0.5;") == "it fits")
    }
  }

  deviceTest("a colour blended by alpha has an alpha, though the image has none") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush](color = "result = color.rgb;", header = "layout(location = 0) out vec3 result;"))
      val formats = VulkanTargetFormats(ArraySeq(VulkanFormat.B10G11R11Float))
      for (blend <- Seq(VulkanBlend.Alpha, VulkanBlend.Premultiplied)) {
        assert(intercept[IllegalArgumentException](program.pipeline(opaque.copy(blend = blend), formats)).getMessage ==
          "test/corners: corners.frag: the colour 0 of the pass is B10G11R11Float, blended by alpha, and the shader writes `vec3` there: " +
            "it needs `layout(location = 0) out vec4`")
      }
      program.pipeline(opaque.copy(blend = VulkanBlend.Add), formats)
    }
  }

  deviceTest("a blend by channel has a second output of the shader and one colour, and no other blend has such an output") {
    if (!device.has(VulkanFeature.DualSourceBlend)) cancel(s"$device has no `${VulkanFeature.DualSourceBlend.vulkanName}`")
    withScope { scope =>
      val two = "layout(location = 0, index = 0) out vec4 result; layout(location = 0, index = 1) out vec4 taken;"
      def why(header: String, body: String, blend: VulkanBlend, colors: VulkanFormat*): String = {
        val program = scope(cornersProgram[CornersPush](color = body, header = header))
        intercept[IllegalArgumentException](program.pipeline(opaque.copy(blend = blend), VulkanTargetFormats(colors.to(ArraySeq)))).getMessage.nn.stripPrefix("test/corners: corners.frag: ")
      }
      import VulkanBlend.{Premultiplied, PremultipliedByChannel}
      import VulkanFormat.Rgba8

      assert(why("layout(location = 0) out vec4 result;", "result = color;", PremultipliedByChannel, Rgba8) ==
        "the colour 0 of the pass is blended by channel, and the shader writes nothing there: it needs `layout(location = 0, index = 1) out vec4`")
      assert(why(two, "result = color; taken = color;", Premultiplied, Rgba8) ==
        "writes an output of `index = 1`, which is for VulkanBlend.PremultipliedByChannel, and the pipeline has Premultiplied")
      assert(why(two, "result = color; taken = color;", PremultipliedByChannel, Rgba8, Rgba8) ==
        "PremultipliedByChannel takes two outputs of the shader for one colour, and the pass has 2")
    }
  }

  cardTest("a program closed while another thread makes a pipeline of it takes the pipeline along") { card =>
    withScope { scope =>
      given device: VulkanDevice = scope(new VulkanDevice(card.instance, on = card))
      // a number of its own, or the driver takes it from its cache
      val heavy = (0 until 60).map(i => s"x = sin(x * ${i + System.nanoTime() % 1_000_000}.5) + cos(x.yzwx);").mkString("vec4 x = color; ", " ", " result = x;")
      val program = cornersProgram[CornersPush](color = heavy)
      val begun = new CountDownLatch(1)
      val formats = VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8), VulkanFormat.D32Float)
      var refusal = ""
      val maker = new VulkanTestThread("maker")({
        // the close waits for a lock that the maker takes again and again: it comes in between two of them, nobody knows which
        val outcomes = Iterator.from(0).take(2000).map { i =>
          begun.countDown()
          Try(program.pipeline(opaque.copy(depthBias = VulkanDepthBias(steps = i.toFloat, pixels = 0f)), formats))
        }
        refusal = outcomes.collectFirst { case Failure(e) => e.getMessage.nn }.getOrElse("none")
      })
      begun.await()
      Thread.sleep(3)
      program.close()
      device.queue.flush()
      maker.join()
      assert(refusal == "a pipeline of test/corners, which is closed")
    }
    card.instance.messages.throwKept()
  }

  test("formats of no pass") {
    assert(refused(VulkanTargetFormats(ArraySeq.empty)) == "a pass that draws neither colour nor depth")
    assert(refused(VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8), VulkanFormat.Rgba8)) ==
      "Rgba8 + Rgba8, samples: 1, layers: 1: a depth among colours, or a colour in place of the depth")
    assert(refused(VulkanTargetFormats(ArraySeq(VulkanFormat.D32Float))).endsWith("a depth among colours, or a colour in place of the depth"))
    assert(refused(VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8), samples = 3)) ==
      "Rgba8, samples: 3, layers: 1: samples are 1, 2, 4 and so on, layers at least 1")
    assert(refused(VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8), layers = 0)).endsWith("layers at least 1"))
  }

  deviceTest("a pipeline of a program that computes, that has no fragment shader for a colour, that is closed; equal arguments give the same one") {
    withScope { scope =>
      val formats = VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8), VulkanFormat.D32Float, samples = 4)
      val compute = scope(computeProgram("layout(local_size_x = 1) in; void main() {}"))
      assert(refused(compute.pipeline(opaque, formats)) == "test/program is a program of test.comp, it computes and has no pipeline to draw with")
      val depthOnly = scope(cornersProgram[CornersPush](color = null))
      assert(refused(depthOnly.pipeline(opaque, formats)) ==
        "test/corners is a program of corners.vert, without a fragment shader, and is to draw colour: Rgba8 + D32Float, samples: 4, layers: 1")

      val program = cornersProgram[CornersPush]()
      val pipeline = program.pipeline(opaque, formats)
      assert(program.pipeline(VulkanPipelineState(), VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8), VulkanFormat.D32Float, samples = 4)) eq pipeline)
      val others = Seq(opaque.copy(cull = VulkanCull.None), opaque.copy(depthCompare = VulkanCompare.Equal), opaque.copy(depthWrite = false),
        opaque.copy(blend = VulkanBlend.Add)).map(program.pipeline(_, formats)) ++
        Seq(formats.copy(samples = 1), formats.copy(layers = 2), formats.copy(depth = null), formats.copy(colors = ArraySeq(VulkanFormat.Rgba16Float)))
          .map(program.pipeline(opaque, _))
      assert((pipeline +: others).map(_.handle).distinct.size == 9 && pipeline.madeInNs > 0)
      program.close()
      assert(program.pipeline(opaque, formats) eq pipeline)
      assert(outOfPlace(program.pipeline(opaque, formats.copy(samples = 2))) == "a pipeline of test/corners, which is closed")
    }
  }

  deviceTest("threads that ask for one pipeline at once get the same one") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush]())
      val states = VulkanCompare.values.map(compare => VulkanPipelineState(depthCompare = compare))
      val formats = VulkanTargetFormats(ArraySeq(VulkanFormat.Rgba8), VulkanFormat.D32Float)
      val found = new ConcurrentLinkedQueue[(VulkanPipelineState, VulkanPipeline)]()
      val threads = Seq.tabulate(4)(i => new VulkanTestThread(s"pipelines $i")({
        for (state <- states) found.add((state, program.pipeline(state, formats)))
      }))
      threads.foreach(_.join())
      val byState = found.toArray(Array.empty[(VulkanPipelineState, VulkanPipeline)]).toSeq.groupMap(_(0))(_(1).handle)
      assert(byState.size == states.length && byState.values.forall(handles => handles.size == 4 && handles.distinct.size == 1))
    }
  }

  deviceTest("a rectangle that is empty or not inside, `writes` before a pass, a closed image; what a pass is not the place for") {
    withScope { scope =>
      val picture = target(scope, "test/picture")
      val pass = passInto("pass", picture.whole)
      val numbers = scope(new VulkanBuffer[Int]("test/numbers", 8))
      val stored = scope(new VulkanImage(VulkanImageInfo("test/stored", VulkanFormat.Rgba8, 4, 4, storage = true)))
      val closed = target(scope, "test/closed")
      val intoClosed = passInto("closed", closed.whole)
      closed.close()
      def begun(before: VulkanCommandList => Any)(render: VulkanCommandList => Any): Unit = device.queue.run("test/list") { list =>
        before(list)
        render(list)
      }

      for ((x, y, width, height) <- Seq((0, 0, 0, 4), (0, 0, 4, 0), (-1, 0, 4, 4), (0, -1, 4, 4), (13, 0, 4, 4), (0, 13, 4, 4), (1, 1, Int.MaxValue, 4))) {
        assert(refused(begun(_ => ())(_.render(pass, x, y, width, height)(_ => ()))) ==
          s"the pass \"pass\" is 16x16, and the rectangle ${width}x$height at ($x, $y) is not inside it or is empty")
      }
      for (declared <- Seq[VulkanCommandList => Any](_.writes(numbers), _.writes(stored.whole))) {
        assert(refused(begun(declared)(_.render(pass)(_ => ()))) == "`writes` before the pass \"pass\": buffers and storage images are written by compute, " +
          "what a pass draws into is in its attachments")
      }
      assert(outOfPlace(begun(_ => ())(_.render(intoClosed)(_ => ()))) == "the list \"test/list\" uses test/closed, which is closed")

      val list = device.queue.begin("test/list")
      list.render(pass) { render =>
        for (use <- Seq[() => Any](() => list.render(pass)(_ => ()), () => list.compute("inner")(_ => ()), () => list.reads(numbers), () => list.end())) {
          assert(outOfPlace(use()) == "the list \"test/list\": inside the bracket \"pass\" only its own commands are recorded, all else goes before it or after it")
        }
        assert(outOfPlace(list.scope("draws")(())) == "the list \"test/list\": the scope \"draws\" goes around the pass \"pass\", " +
          "for inside one of several layers a time takes a place for each of them")
      }
      list.close()
    }
  }

  deviceTest("a rectangle within a pass that is empty or not inside, a depth cleared where there is none, both after the end") {
    withScope { scope =>
      val pass = passInto("pass", target(scope, "test/picture").whole)
      val list = device.queue.begin("test/list")
      var kept: VulkanRenderCommands | Null = null
      list.render(pass, x = 2, y = 4, width = 8, height = 6) { render =>
        kept = render
        render.within(2, 4, 8, 6)
        for ((x, y, width, height) <- Seq((2, 4, 0, 1), (2, 4, 1, 0), (1, 4, 1, 1), (2, 3, 1, 1), (9, 4, 2, 1), (2, 9, 1, 2), (3, 4, Int.MaxValue, 1))) {
          assert(refused(render.within(x, y, width, height)) ==
            s"the pass \"pass\": the rectangle ${width}x$height at ($x, $y) is empty or not inside its own 8x6 at (2, 4)")
        }
        assert(refused(render.clearDepth(0f)) == "the pass \"pass\" has no depth to clear")
      }
      assert(outOfPlace(kept.nn.within(2, 4, 1, 1)).contains("after the end of the bracket"))
      assert(outOfPlace(kept.nn.clearDepth(0f)).contains("after the end of the bracket"))
      list.close()
    }
  }

  deviceTest("a pipeline for other formats; draws before what they need, out of the indices, after the end") {
    withScope { scope =>
      val picture = target(scope, "test/picture")
      val pass = passInto("pass", picture.whole)
      val program = scope(cornersProgram[CornersPush]())
      val pipeline = program.pipeline(opaque, pass)
      val indices = scope(new VulkanIndexBuffer("test/indices", VulkanIndexType.UInt16, 8))
      val closedIndices = scope(new VulkanIndexBuffer("test/closed", VulkanIndexType.UInt16, 8))
      closedIndices.close()
      val closed = cornersProgram[CornersPush]()
      val ofClosed = closed.pipeline(opaque, pass)
      closed.close()

      val list = device.queue.begin("test/list")
      var kept: VulkanRenderCommands | Null = null
      list.render(pass) { render =>
        kept = render
        assert(outOfPlace(render.draw(3)) == "the list \"test/list\": no program is bound")
        assert(refused(render.bind(program.pipeline(opaque, pass.targets.copy(samples = 4)))) ==
          "the pass \"pass\" draws into Rgba8, samples: 1, layers: 1, and the pipeline of test/corners is for Rgba8, samples: 4, layers: 1")
        assert(outOfPlace(render.bind(ofClosed)) == "test/corners is bound, and it is closed")
        render.bind(pipeline)
        assert(outOfPlace(render.draw(3)) == "test/corners runs, and nothing was pushed for it")
        assert(outOfPlace(render.drawIndexed(3)) == "test/corners runs, and nothing was pushed for it")
        render.push(CornersPush(list.write(6)(i => everywhere(red)(i))))
        assert(outOfPlace(render.drawIndexed(3)) == "the list \"test/list\": an indexed draw before `indices`")
        assert(outOfPlace(render.indices(closedIndices.all)) == "the list \"test/list\" uses test/closed, which is closed")
        render.indices(indices.slice(2, 4))
        for ((count, instances, first) <- Seq((3, 1, 2), (5, 1, 0), (3, 1, -1), (-1, 1, 0), (3, -1, 0), (Int.MaxValue, 1, 4))) {
          assert(refused(render.drawIndexed(count, instances, first)) ==
            s"a draw of $count indices from $first, $instances instances, out of 4 of test/indices")
        }
        assert(refused(render.draw(-3)) == "a draw of -3 vertices, 1 instances")
        assert(refused(render.draw(3, instances = -1)) == "a draw of 3 vertices, -1 instances")
      }
      assert(outOfPlace(kept.nn.bind(pipeline)) == "the list \"test/list\": test/corners is bound after the end of the bracket")
      assert(outOfPlace(kept.nn.indices(indices.all)) == "the list \"test/list\": test/indices is bound after the end of the bracket")
      assert(outOfPlace(kept.nn.draw(3)) == "the list \"test/list\": no program is bound")
      list.render(pass) { render =>
        render.bind(pipeline)
        render.push(CornersPush(list.write(6)(i => everywhere(red)(i))))
        assert(outOfPlace(render.drawIndexed(3)) == "the list \"test/list\": an indexed draw before `indices`")
      }
      list.close()
    }
  }

  deviceTest("a push into a pass: a picture it draws into, also by a resolve; a storage image, an output, a buffer written and not declared") {
    withScope { scope =>
      val sampling = scope(cornersProgram[TexturePush](color = "result = texture(sampler2D(textures[push.picture], samplers[push.near]), vec2(0.5));"))
      val storing = scope(cornersProgram[DrawStoresPush](color = "result = vec4(push.to);"))
      val counting = scope(cornersProgram[CountedPush](color = "push.count.at[0] = 1; result = color;"))
      val sampler = device.samplers(VulkanSamplerInfo())
      val layered = target(scope, "test/layered", layers = 3)
      val many = target(scope, "test/many", samples = 4)
      val mean = target(scope, "test/mean")
      val stored = scope(new VulkanImage(VulkanImageInfo("test/stored", VulkanFormat.Rgba8, 16, 16, target = true, storage = true)))
      val numbers = scope(new VulkanBuffer[Int]("test/numbers", 8))
      val corners = scope(new VulkanBuffer[DrawCorner]("test/corners", 6))
      val pass = passInto("pass", layered.view(layers = 1 to 1))
      val resolving = new VulkanRenderPass("pass", ArraySeq(VulkanAttachment(many.whole, black, resolve = VulkanResolve.Average(mean.whole))))
      val intoStored = passInto("pass", stored.whole)
      def pushed(program: VulkanProgram, pass: VulkanRenderPass, before: VulkanCommandList => Any = _ => ())(push: VulkanRenderCommands => Unit): Unit = {
        device.queue.run("test/list") { list =>
          before(list)
          list.render(pass) { render =>
            render.bind(program.pipeline(opaque, pass))
            push(render)
          }
        }
      }

      val one = layered.view(layers = 1 to 1)
      assert(outOfPlace(pushed(sampling, pass)(_.push(TexturePush(corners.address, one.texture, sampler)))) ==
        s"test/corners: TexturePush.picture is ${one.texture.index}, test/layered (mips 0..0, layers 1..1), and the pass \"pass\" draws into " +
          "test/layered (mips 0..0, layers 1..1): it is read after the pass")
      assert(outOfPlace(pushed(sampling, resolving)(_.push(TexturePush(corners.address, mean.whole.texture, sampler)))) ==
        s"test/corners: TexturePush.picture is ${mean.whole.texture.index}, test/mean, and the pass \"pass\" draws into test/mean: it is read after the pass")
      pushed(sampling, pass)(_.push(TexturePush(corners.address, layered.view(layers = 0 to 0).texture, sampler)))

      assert(outOfPlace(pushed(storing, intoStored)(_.push(DrawStoresPush(corners.address, stored.whole.storage)))) ==
        "test/corners: DrawStoresPush.to is test/stored, and the pass \"pass\" only draws: buffers and storage images are written by compute")
      assert(outOfPlace(pushed(counting, pass)(_.push(CountedPush(corners.address, numbers.output)))) ==
        "test/corners: CountedPush.count is test/numbers, and the pass \"pass\" only draws: buffers and storage images are written by compute")
      def written(list: VulkanCommandList): Unit = list.writes(corners).compute("before")(_ => ())
      assert(outOfPlace(pushed(sampling, resolving, written)(_.push(TexturePush(corners.address, layered.view(layers = 0 to 0).texture, sampler)))) ==
        "test/corners: TexturePush.corners is test/corners, which a bracket of this list has written, and the bracket \"pass\" does not declare that it reads it: " +
          "list.reads(buffer) goes before it")
      pushed(sampling, resolving, list => { written(list); list.reads(corners) })(
        _.push(TexturePush(corners.address, layered.view(layers = 0 to 0).texture, sampler)))
    }
  }

  deviceTest("a pass that keeps what nobody has drawn, what a list after it draws, or what a pass has dropped, wholly") {
    withScope { scope =>
      val picture = target(scope, "test/picture")
      val kept = passInto("kept", picture.whole, VulkanLoad.Keep)
      val drawn = passInto("drawn", picture.whole)
      val dropped = new VulkanRenderPass("dropped", ArraySeq(VulkanAttachment(picture.whole, black, store = false)))
      def of(passes: VulkanRenderPass*): VulkanCommandList = device.queue.record("test/list")(list => passes.foreach(list.render(_)(_ => ())))
      def submit(lists: VulkanCommandList*): Unit = device.queue.submit(lists*)
      val nothing = "mip 0 of layer 0 of test/picture is copied or loaded by a pass, and nothing is there: it was never written, " +
        "or a pass with `store = false` was the last"
      def refusedBySubmit(lists: VulkanCommandList*): Unit = {
        assert(outOfPlace(submit(lists*)) == s"the list \"test/list\": $nothing")
        lists.foreach(_.close())
      }

      refusedBySubmit(of(kept))
      refusedBySubmit(of(kept), of(drawn))
      refusedBySubmit(of(drawn), of(dropped), of(kept))
      submit(of(drawn), of(kept), of(dropped, drawn), of(kept))
      submit(of(kept))
      submit(of(kept, dropped))
      refusedBySubmit(of(kept))
      assert(outOfPlace(of(drawn, dropped, kept)) == nothing)
      submit(of(drawn), device.queue.record("test/part")(_.render(dropped, 0, 0, 8, 16)(_ => ())), of(kept))
    }
  }
}

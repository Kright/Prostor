package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanGlslSuite.groups
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.VulkanTestPictures.{noise, upload}
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq
import scala.util.Random

/** What passes and pipelines make of pictures. The barriers around attachments are seen by the validation layer. */
class VulkanRenderSuite extends VulkanDrawSuite {
  deviceTest("the front of a triangle goes counter-clockwise with y up; Back, Front and None drop what they say") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush]())
      val picture = target(scope, "test/picture")
      val pass = passInto("culling", picture.whole)
      val front = quad(-1f, 0f, 0f, 1f, red)
      val back = quad(0f, 0f, 1f, 1f, green).grouped(3).flatMap(_.reverse).toSeq
      for ((cull, seesFront, seesBack) <- Seq((VulkanCull.Back, true, false), (VulkanCull.Front, false, true), (VulkanCull.None, true, true))) {
        device.queue.run("test/culling")(list => list.render(pass) { render =>
          draw(list, render, program.pipeline(VulkanPipelineState(cull = cull), pass))(front ++ back)
        })
        val seen = VulkanTestPixels.of(picture.whole)
        assert(seen.rgba(4, 4) == bytes(if (seesFront) red else Seq(0f, 0f, 0f, 1f)), cull)
        assert(seen.rgba(12, 4) == bytes(if (seesBack) green else Seq(0f, 0f, 0f, 1f)), cull)
        assert(seen.rgba(4, 12) == Seq(0, 0, 0, 255) && seen.rgba(12, 12) == Seq(0, 0, 0, 255))
      }
    }
  }

  deviceTest("two layers of an array are drawn at once and told by gl_ViewIndex, with a depth of their own; the other layers stay") {
    withScope { scope =>
      val shifted = "vec4(corner.x + (gl_ViewIndex == 0 ? -0.5 : 0.5), corner.y, corner.z, corner.w)"
      val program = scope(cornersProgram[CornersPush](place = shifted, color = "result = vec4(color.r, gl_ViewIndex, color.b, 1.0);",
        header = "layout(location = 0) out vec4 result;"))
      val picture = target(scope, "test/picture", layers = 4)
      val depth = target(scope, "test/depth", VulkanFormat.D32Float, layers = 2)
      upload(picture.whole, noise(picture.whole, seed = 1))
      val before = Seq(0, 3).map(layer => VulkanTestPixels.of(picture.view(layers = layer to layer)))
      val pass = passInto("two eyes", picture.view(layers = 1 to 2), depth = VulkanAttachment(depth.whole, far))
      val list = device.queue.record("test/eyes") { list =>
        list.scope("around")(list.render(pass) { render =>
          val pipeline = program.pipeline(opaque, pass)
          draw(list, render, pipeline)(quad(-0.5f, -1f, 0.5f, 1f, red, z = 0.75f))
          draw(list, render, pipeline)(quad(-0.5f, -1f, 0.5f, 1f, blue, z = 0.5f))
        })
        list.scope("after")(())
      }
      device.queue.submit(list).await()
      val record = list.record
      assert(Seq.tabulate(record.rowCount)(i => (record.kindOf(i), record.labelOf(i), record.parentOf(i))) == Seq(
        (VulkanRowKind.Scope, "around", -1), (VulkanRowKind.Render, "two eyes", 0), (VulkanRowKind.Scope, "after", -1)))
      // llvmpipe takes a stamp that follows another at once after the drawing: its time of a pass inside a scope may be below 0
      assert((0 until 3).forall(record.gpuNsOf(_) != VulkanRecord.unknown) && record.gpuNsOf(1) <= record.gpuNsOf(0) || !device.has(VulkanFeature.Timestamps))

      val eyes = Seq(1, 2).map(layer => VulkanTestPixels.of(picture.view(layers = layer to layer)).save(s"eye-$layer"))
      for ((x, y) <- eyes.head.all) {
        assert(eyes(0).rgba(x, y) == (if (x < 8) Seq(255, 0, 0, 255) else Seq(0, 0, 0, 255)), s"at $x, $y")
        assert(eyes(1).rgba(x, y) == (if (x < 8) Seq(0, 0, 0, 255) else Seq(255, 255, 0, 255)), s"at $x, $y")
      }
      for ((layer, i) <- Seq(0, 3).zipWithIndex) {
        val now = VulkanTestPixels.of(picture.view(layers = layer to layer))
        assert(now.all.forall((x, y) => now.isSame(before(i), x, y)))
      }
    }
  }

  deviceTest("one layer has the view 0, whichever layer and mip it is") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush](color = "result = vec4(gl_ViewIndex == 0, 0.0, 0.0, 1.0);"))
      val picture = target(scope, "test/picture", layers = 3, mips = 3)
      upload(picture.whole, noise(picture.whole, seed = 2))
      val others = Seq((0, 2), (1, 1), (2, 2)).map((mip, layer) => picture.view(mip to mip, layer to layer))
      val before = others.map(VulkanTestPixels.of)
      val small = picture.view(mips = 1 to 1, layers = 2 to 2)
      val pass = passInto("small", small)
      device.queue.run("test/small")(_.render(pass)(_ => ()))
      device.queue.run("test/small")(list => list.render(pass)(render => draw(list, render, program.pipeline(opaque, pass))(everywhere(green))))
      val seen = VulkanTestPixels.of(small)
      assert(seen.width == 8 && seen.all.forall((x, y) => seen.rgba(x, y) == Seq(255, 0, 0, 255)))
      for ((view, i) <- others.zipWithIndex) {
        val now = VulkanTestPixels.of(view)
        assert(now.all.forall((x, y) => now.isSame(before(i), x, y)))
      }
    }
  }

  deviceTest("passes one after another into one picture and one depth: Keep adds to what is there, in the list and in the next one, Clear does not") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush]())
      val picture = target(scope, "test/picture")
      val depth = target(scope, "test/depth", VulkanFormat.D32Float)
      val cleared = passInto("cleared", picture.whole, depth = VulkanAttachment(depth.whole, far))
      val kept = passInto("kept", picture.whole, VulkanLoad.Keep, VulkanAttachment(depth.whole, VulkanLoad.Keep))
      val pipeline = program.pipeline(opaque, cleared)
      assert(program.pipeline(opaque, kept) eq pipeline)
      def drawing(list: VulkanCommandList, pass: VulkanRenderPass)(corners: Seq[DrawCorner]): Unit =
        list.render(pass)(render => draw(list, render, pipeline)(corners))

      for (isOneList <- Seq(true, false)) {
        val steps = Seq[VulkanCommandList => Unit](
          list => drawing(list, cleared)(everywhere(green)),
          list => drawing(list, cleared)(quad(-1f, -1f, 0f, 1f, red, z = 0.5f)),
          list => drawing(list, kept)(everywhere(blue, z = 0.25f)),
          list => drawing(list, kept)(quad(-1f, 0f, 1f, 1f, green, z = 0.75f)))
        if (isOneList) device.queue.run("test/one")(list => steps.foreach(_(list)))
        else device.queue.submit(steps.reverse.map(device.queue.record("test/each")(_)).reverse*)

        val seen = VulkanTestPixels.of(picture.whole).save("kept")
        for ((x, y) <- seen.all) assert(seen.rgba(x, y) == bytes(if (y < 8) green else if (x < 8) red else blue), s"at $x, $y")
      }
    }
  }

  deviceTest("a picture that is discarded is what is drawn over all of it") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush]())
      val picture = target(scope, "test/picture")
      val pass = passInto("over all", picture.whole, VulkanLoad.Discard)
      device.queue.run("test/discard")(list => list.render(pass)(render => draw(list, render, program.pipeline(opaque, pass))(everywhere(blue))))
      val seen = VulkanTestPixels.of(picture.whole)
      assert(seen.all.forall((x, y) => seen.rgba(x, y) == bytes(blue)))
    }
  }

  deviceTest("outside the rectangle nothing is touched, by a clear, a draw, a resolve; -1 to 1 is the rectangle, y up") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush]())
      val picture = target(scope, "test/picture", size = 32)
      val many = target(scope, "test/many", size = 32, samples = 4)
      val resolved = target(scope, "test/resolved", size = 32)
      val images = Seq(picture, resolved)
      images.foreach(image => upload(image.whole, noise(image.whole, seed = 3)))
      val before = images.map(image => VulkanTestPixels.of(image.whole))
      val white = VulkanLoad.Clear(1f, 1f, 1f, 1f)
      val passes = Seq(
        passInto("plain", picture.whole, white),
        new VulkanRenderPass("resolved", ArraySeq(VulkanAttachment(many.whole, white, store = false, VulkanResolve.Average(resolved.whole)))))
      val rectangles = Seq((x = 1, y = 2, width = 8, height = 8, color = red), (x = 9, y = 2, width = 12, height = 8, color = green),
        (x = 20, y = 16, width = 12, height = 16, color = blue))
      device.queue.run("test/rectangles") { list =>
        for (pass <- passes; at <- rectangles) list.render(pass, at.x, at.y, at.width, at.height) { render =>
          draw(list, render, program.pipeline(opaque, pass))(quad(-3f, 0f, 0f, 3f, at.color) ++ quad(0.5f, -5f, 9f, -0.5f, at.color))
        }
      }
      for ((image, i) <- images.zipWithIndex) {
        val seen = VulkanTestPixels.of(image.whole).save(s"rectangles-$i")
        for ((x, y) <- seen.all) {
          val at = rectangles.find(at => x >= at.x && x < at.x + at.width && y >= at.y && y < at.y + at.height)
          val expected = at.fold(before(i).rgba(x, y)) { at =>
            val (right, down) = ((x - at.x) * 4 / at.width, (y - at.y) * 4 / at.height)
            bytes(if ((right < 2 && down < 2) || (right == 3 && down == 3)) at.color else Seq.fill(4)(1f))
          }
          assert(seen.rgba(x, y) == expected, s"at $x, $y of $i")
        }
      }
    }
  }

  deviceTest("many rectangles within one pass, their depth cleared or not, are what a pass for each makes, and nothing else is touched") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush]())
      val rectangles = Seq((x = 3, y = 2, width = 8, height = 8, isCleared = true), (x = 11, y = 2, width = 12, height = 8, isCleared = false),
        (x = 20, y = 16, width = 9, height = 14, isCleared = true), (x = 4, y = 20, width = 1, height = 1, isCleared = true))
      // of the two, one is nearer than the depth that is there, and one is farther
      val corners = quad(-3f, 0f, 0f, 3f, red, z = 0.7f) ++ quad(0f, -5f, 9f, 0.5f, green, z = 0.3f)
      val pictures = Seq(true, false).map { inOne =>
        val color = target(scope, "test/color", size = 32)
        val depth = target(scope, "test/depth", VulkanFormat.D32Float, size = 32)
        upload(color.whole, noise(color.whole, seed = 4))
        val kept = passInto("kept", color.whole, VulkanLoad.Keep, VulkanAttachment(depth.whole, VulkanLoad.Keep))
        val cleared = passInto("cleared", color.whole, VulkanLoad.Keep, VulkanAttachment(depth.whole, far))
        val pipeline = program.pipeline(opaque, kept)
        device.queue.run("test/rectangles") { list =>
          list.render(new VulkanRenderPass("half", ArraySeq.empty, VulkanAttachment(depth.whole, VulkanLoad.ClearDepth(0.5f))))(_ => ())
          if (inOne) list.render(kept, x = 3, y = 2, width = 26, height = 28) { render =>
            for (at <- rectangles) {
              render.within(at.x, at.y, at.width, at.height)
              if (at.isCleared) render.clearDepth(0f)
              draw(list, render, pipeline)(corners)
            }
          }
          else for (at <- rectangles) list.render(if (at.isCleared) cleared else kept, at.x, at.y, at.width, at.height)(draw(list, _, pipeline)(corners))
        }
        Seq(color, depth).map(image => VulkanTestPixels.of(image.whole))
      }
      for ((one, apart) <- pictures(0).zip(pictures(1)); (x, y) <- one.all) assert(one.isSame(apart, x, y), s"at $x, $y")
      val Seq(color, depth) = pictures.head
      assert(color.rgba(4, 3) == bytes(red) && color.rgba(9, 8) == bytes(green) && color.rgba(21, 8) != bytes(green))
      assert(depth.float(9, 3) == 0f && depth.float(21, 3) == 0.5f && depth.float(0, 0) == 0.5f && depth.float(31, 31) == 0.5f)
    }
  }

  deviceTest("each way to resolve: the mean of colours; of depths the first sample, and the least and the greatest where the device has them") {
    withScope { scope =>
      val program = scope(cornersProgram[MaskPush](color = "gl_SampleMask[0] = push.samples; result = color;"))
      val layers = 2
      val color = target(scope, "test/color", layers = layers, samples = 4)
      val depth = target(scope, "test/depth", VulkanFormat.D32Float, layers = layers, samples = 4)
      val mean = target(scope, "test/mean", layers = layers)
      val resolved = target(scope, "test/resolved", VulkanFormat.D32Float, layers = layers)
      val depths = Seq(0.5f, 0.25f, 0.75f, 0.625f)
      val colors = Seq(red, green, blue, green)
      val ways = Seq[(VulkanResolve, Float)](VulkanResolve.Sample0(resolved.whole) -> 0.5f) ++
        (if (device.has(VulkanFeature.DepthResolveMinMax)) Seq(VulkanResolve.Min(resolved.whole) -> 0.25f, VulkanResolve.Max(resolved.whole) -> 0.75f) else Seq())
      info(s"${ways.size} ways for depth")

      for ((way, expected) <- ways; isLater <- Seq(false, true)) {
        val average = VulkanResolve.Average(mean.whole)
        val drawn = new VulkanRenderPass("drawn",
          ArraySeq(VulkanAttachment(color.whole, black, store = isLater, if (isLater) null else average)),
          VulkanAttachment(depth.whole, far, store = isLater, if (isLater) null else way))
        val later = new VulkanRenderPass("later",
          ArraySeq(VulkanAttachment(color.whole, VulkanLoad.Keep, store = false, average)),
          VulkanAttachment(depth.whole, VulkanLoad.Keep, store = false, way))
        device.queue.run("test/resolves") { list =>
          list.render(drawn) { render =>
            render.bind(program.pipeline(opaque, drawn))
            for (sample <- 0 until 4) {
              val corners = everywhere(colors(sample), depths(sample))
              render.push(MaskPush(list.write(corners.size)(i => corners(i)), samples = 1 << sample))
              render.draw(corners.size)
            }
          }
          if (isLater) list.render(later)(_ => ())
        }
        for (layer <- 0 until layers) {
          val (seenMean, seenDepth) = (VulkanTestPixels.of(mean.view(layers = layer to layer)), VulkanTestPixels.of(resolved.view(layers = layer to layer)))
          assert(seenDepth.all.forall((x, y) => seenDepth.float(x, y) == expected), s"$way, a pass of its own: $isLater")
          assert(seenMean.all.forall((x, y) => seenMean.rgba(x, y).lazyZip(Seq(63.75, 127.5, 63.75, 255.0)).forall((a, b) => Math.abs(a - b) <= 1)))
        }
      }
    }
  }

  deviceTest("a depth that one pass resolves is tested by the next, with a barrier between two uses that are the same") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush]())
      val many = target(scope, "test/many", VulkanFormat.D32Float, samples = 4)
      val depth = target(scope, "test/depth", VulkanFormat.D32Float)
      val picture = target(scope, "test/picture")
      val resolving = new VulkanRenderPass("resolving", ArraySeq.empty,
        VulkanAttachment(many.whole, VulkanLoad.ClearDepth(0.5f), store = false, VulkanResolve.Sample0(depth.whole)))
      val testing = passInto("testing", picture.whole, depth = VulkanAttachment(depth.whole, VulkanLoad.Keep))
      device.queue.run("test/resolved") { list =>
        list.render(resolving)(_ => ())
        list.render(testing) { render =>
          val pipeline = program.pipeline(opaque, testing)
          draw(list, render, pipeline)(quad(-1f, -1f, 0f, 1f, red, z = 0.75f))
          draw(list, render, pipeline)(quad(0f, -1f, 1f, 1f, green, z = 0.25f))
        }
      }
      val seen = VulkanTestPixels.of(picture.whole)
      for ((x, y) <- seen.all) assert(seen.rgba(x, y) == (if (x < 8) bytes(red) else Seq(0, 0, 0, 255)), s"at $x, $y")
    }
  }

  deviceTest("a depth alone is drawn by a vertex shader alone, and it is reversed: what is nearer stays, in any order, up to 10 km and farther") {
    withScope { scope =>
      // depth is near / distance, as of a camera without a far plane
      val inPerspective = "vec4(corner.x * corner.w, corner.y * corner.w, 0.1, corner.w)"
      val program = scope(cornersProgram[CornersPush](place = inPerspective, color = null))
      val depth = target(scope, "test/depth", VulkanFormat.D32Float)
      val pass = new VulkanRenderPass("depth", ArraySeq.empty, VulkanAttachment(depth.whole, far))
      val metres = Seq(10000f, 10000.5f, 1f)
      for (order <- metres.indices.permutations) {
        device.queue.run("test/depth")(list => list.render(pass) { render =>
          order.foreach(i => draw(list, render, program.pipeline(opaque, pass))(quad(-1f, -1f, 1f - i * 0.5f, 1f, red, w = metres(i))))
        })
        val seen = VulkanTestPixels.of(depth.whole)
        assert(seen.float(2, 8) == 0.1f && Math.abs(seen.float(14, 8) * 10000 / 0.1f - 1) < 1e-6)
        assert(seen.float(10, 8) == seen.float(14, 8))
      }
    }
  }

  deviceTest("after a prepass the colour of an equal depth has no holes and no strangers, with four samples") {
    withScope { scope =>
      val inPerspective = "vec4(corner.x, corner.y * 1.7, 0.1, corner.w)"
      val depthProgram = scope(cornersProgram[CornersPush](place = inPerspective, color = null))
      val colorProgram = scope(cornersProgram[CornersPush](place = inPerspective))
      val size = 256
      val Seq(once, twice) = Seq("once", "twice").map(name => target(scope, s"test/$name", size = size))
      val color = target(scope, "test/color", size = size, samples = 4)
      val depth = target(scope, "test/depth", VulkanFormat.D32Float, size = size, samples = 4)
      val random = new Random(5)
      val corners = ArraySeq.fill(3000) {
        val (x, y, distance) = (random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1, 1f + random.nextFloat() * 20)
        val shade = Seq.fill(3)(random.nextFloat()) :+ 1f
        Seq.fill(3)(DrawCorner((x + random.nextFloat() * 0.4f) * distance, (y + random.nextFloat() * 0.4f) / 1.7f * distance, 0f,
          distance + random.nextFloat(), shade(0), shade(1), shade(2), shade(3)))
      }.flatten
      def drawn(to: VulkanImage, ofDepth: VulkanAttachment): VulkanRenderPass = new VulkanRenderPass("colour",
        ArraySeq(VulkanAttachment(color.whole, black, store = false, VulkanResolve.Average(to.whole))), ofDepth)

      val prepass = new VulkanRenderPass("prepass", ArraySeq.empty, VulkanAttachment(depth.whole, far))
      val alone = drawn(once, VulkanAttachment(depth.whole, far, store = false))
      val after = drawn(twice, VulkanAttachment(depth.whole, VulkanLoad.Keep))
      val bothSides = VulkanPipelineState(cull = VulkanCull.None)
      device.queue.run("test/prepass") { list =>
        list.render(alone)(render => draw(list, render, colorProgram.pipeline(bothSides, alone))(corners))
        list.render(prepass)(render => draw(list, render, depthProgram.pipeline(bothSides, prepass))(corners))
        val equal = bothSides.copy(depthCompare = VulkanCompare.Equal, depthWrite = false)
        list.render(after)(render => draw(list, render, colorProgram.pipeline(equal, after))(corners))
      }
      val (expected, seen) = (VulkanTestPixels.of(once.whole).save("without-prepass"), VulkanTestPixels.of(twice.whole).save("after-prepass"))
      val covered = seen.all.count((x, y) => seen.rgba(x, y) != Seq(0, 0, 0, 255))
      info(s"$covered pixels of ${size * size} are covered")
      assert(covered > size * size / 2)
      assert(seen.all.forall((x, y) => seen.isSame(expected, x, y)))
    }
  }

  deviceTest("each comparison keeps what it says of a depth before, equal and behind; without depthWrite it stays") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush]())
      val picture = target(scope, "test/picture")
      val depth = target(scope, "test/depth", VulkanFormat.D32Float)
      val pass = passInto("compare", picture.whole, depth = VulkanAttachment(depth.whole, VulkanLoad.ClearDepth(0.5f)))
      val drawnOver = Map(VulkanCompare.Greater -> Seq(false, false, true), VulkanCompare.GreaterOrEqual -> Seq(false, true, true),
        VulkanCompare.Equal -> Seq(false, true, false), VulkanCompare.Less -> Seq(true, false, false), VulkanCompare.Always -> Seq(true, true, true),
        VulkanCompare.LessOrEqual -> Seq(true, true, false), VulkanCompare.NotEqual -> Seq(true, false, true), VulkanCompare.Never -> Seq(false, false, false))
      for (compare <- VulkanCompare.values; isWritten <- Seq(true, false)) {
        val state = VulkanPipelineState(depthCompare = compare, depthWrite = isWritten)
        device.queue.run("test/compare")(list => list.render(pass) { render =>
          for ((z, i) <- Seq(0.25f, 0.5f, 0.75f).zipWithIndex) {
            draw(list, render, program.pipeline(state, pass))(quad(-1f + i * 0.5f, -1f, -0.5f + i * 0.5f, 1f, red, z))
          }
        })
        val (seen, seenDepth) = (VulkanTestPixels.of(picture.whole), VulkanTestPixels.of(depth.whole))
        for ((z, i) <- Seq(0.25f, 0.5f, 0.75f).zipWithIndex) {
          assert((seen.rgba(2 + 4 * i, 8).head == 255) == drawnOver(compare)(i), s"$compare of $z")
          assert(seenDepth.float(2 + 4 * i, 8) == (if (drawnOver(compare)(i) && isWritten) z else 0.5f), s"$compare of $z, written: $isWritten")
        }
      }
    }
  }

  deviceTest("a depth nearer than the near plane is cut off, or clamped where the device can") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush](color = null))
      val depth = target(scope, "test/depth", VulkanFormat.D32Float)
      val pass = new VulkanRenderPass("clamp", ArraySeq.empty, VulkanAttachment(depth.whole, far))
      for (isClamped <- Seq(false) ++ Option.when(device.has(VulkanFeature.DepthClamp))(true)) {
        val pipeline = program.pipeline(VulkanPipelineState(depthClamp = isClamped), pass)
        device.queue.run("test/clamp")(list => list.render(pass)(render => draw(list, render, pipeline)(everywhere(red, z = 1.5f))))
        assert(VulkanTestPixels.of(depth.whole).float(8, 8) == (if (isClamped) 1f else 0f))
      }
    }
  }

  deviceTest("each blend of a half-transparent colour over another, the alpha of the target too") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush]())
      val picture = target(scope, "test/picture", VulkanFormat.Rgba8)
      val pass = passInto("blend", picture.whole, VulkanLoad.Clear(0f, 0.4f, 0.8f, 0.5f))
      val over = Seq(0.6f, 0.2f, 0f, 0.25f)
      val expected = Map(
        VulkanBlend.Opaque -> over,
        VulkanBlend.Alpha -> Seq(0.15f, 0.35f, 0.6f, 0.625f),
        VulkanBlend.Premultiplied -> Seq(0.6f, 0.5f, 0.6f, 0.625f),
        VulkanBlend.Add -> Seq(0.6f, 0.6f, 0.8f, 0.75f))
      for (blend <- VulkanBlend.values if !blend.hasTwoOutputs) {
        device.queue.run("test/blend")(list => list.render(pass) { render =>
          draw(list, render, program.pipeline(VulkanPipelineState(blend = blend), pass))(everywhere(over))
        })
        val seen = VulkanTestPixels.of(picture.whole).rgba(8, 8)
        assert(seen.lazyZip(bytes(expected(blend))).forall((a, b) => Math.abs(a - b) <= 1), s"$blend: $seen")
      }
    }
  }

  deviceTest("a blend by channel takes from each of them its own share, and from the alpha of the target that of the second output") {
    if (!device.has(VulkanFeature.DualSourceBlend)) cancel(s"$device has no `${VulkanFeature.DualSourceBlend.vulkanName}`")
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush](color = "result = color; taken = vec4(1.0, 0.5, 0.25, 0.75);",
        header = "layout(location = 0, index = 0) out vec4 result; layout(location = 0, index = 1) out vec4 taken;"))
      val picture = target(scope, "test/picture", VulkanFormat.Rgba8)
      val pass = passInto("blend", picture.whole, VulkanLoad.Clear(0.4f, 0.4f, 0.8f, 0.8f))
      val pipeline = program.pipeline(VulkanPipelineState(blend = VulkanBlend.PremultipliedByChannel), pass)
      device.queue.run("test/blend")(list => list.render(pass)(render => draw(list, render, pipeline)(everywhere(Seq(0.1f, 0.2f, 0f, 0.25f)))))
      val seen = VulkanTestPixels.of(picture.whole).rgba(8, 8)
      assert(seen.lazyZip(bytes(Seq(0.1f, 0.4f, 0.6f, 0.45f))).forall((a, b) => Math.abs(a - b) <= 1), seen)
    }
  }

  deviceTest("cut-outs by gl_SampleMask: what two draws share out covers each sample once, colour and depth") {
    withScope { scope =>
      val program = scope(cornersProgram[MaskPush](color = "gl_SampleMask[0] = push.samples; result = color;"))
      val depthOnly = scope(cornersProgram[MaskPush](color = "gl_SampleMask[0] = push.samples;", header = ""))
      val color = target(scope, "test/color", samples = 4)
      val resolved = target(scope, "test/resolved")
      val depth = target(scope, "test/depth", VulkanFormat.D32Float, samples = 4)
      val prepass = new VulkanRenderPass("prepass", ArraySeq.empty, VulkanAttachment(depth.whole, far))
      val pass = new VulkanRenderPass("cut-outs", ArraySeq(VulkanAttachment(color.whole, black, store = false, VulkanResolve.Average(resolved.whole))),
        VulkanAttachment(depth.whole, VulkanLoad.Keep))
      val shares = Seq((red, 0.5f, 7), (green, 0.25f, 8))
      device.queue.run("test/cut-outs") { list =>
        def drawShares(render: VulkanRenderCommands, pipeline: VulkanPipeline): Unit = for ((shade, z, samples) <- shares) {
          val corners = quad(-1f, -1f, 0f, 1f, shade, z)
          render.bind(pipeline)
          render.push(MaskPush(list.write(corners.size)(i => corners(i)), samples))
          render.draw(corners.size)
        }
        list.render(prepass)(drawShares(_, depthOnly.pipeline(opaque, prepass)))
        val equal = VulkanPipelineState(depthCompare = VulkanCompare.Equal, depthWrite = false, blend = VulkanBlend.Add)
        list.render(pass)(drawShares(_, program.pipeline(equal, pass)))
      }
      val seen = VulkanTestPixels.of(resolved.whole).save("cut-outs")
      for ((x, y) <- seen.all) {
        val expected = if (x < 8) Seq(191.25, 63.75, 0.0) else Seq(0.0, 0.0, 0.0)
        assert(seen.rgba(x, y).lazyZip(expected).forall((a, b) => Math.abs(a - b) <= 1), s"at $x, $y: ${seen.rgba(x, y)}")
      }
    }
  }

  deviceTest("indices of both widths out of a part of a buffer, moved by vertexOffset; instances from the first one") {
    withScope { scope =>
      val program = scope(cornersProgram[CornersPush](place = "vec4(corner.x + gl_InstanceIndex, corner.y, corner.z, corner.w)"))
      val picture = target(scope, "test/picture")
      val pass = passInto("indexed", picture.whole)
      val pipeline = program.pipeline(opaque, pass)
      // a quarter of the width; the corners 5 to 8 of the buffer
      val corners = Seq.fill(5)(DrawCorner(9f, 9f, 9f, 1f, 1f, 1f, 1f, 1f)) ++
        Seq((-3f, -1f), (-2.5f, -1f), (-3f, 1f), (-2.5f, 1f)).map((x, y) => DrawCorner(x, y, 0.5f, 1f, 1f, 0f, 0f, 1f))
      for (indexType <- VulkanIndexType.values) {
        val indices = scope(new VulkanIndexBuffer(s"test/$indexType", indexType, 12))
        device.uploads.write(indices.all)(ArraySeq(9, 9, 9, 9, 0, 1, 2, 2, 1, 3, 9, 9))
        device.queue.run("test/indexed")(list => list.render(pass) { render =>
          render.bind(pipeline)
          render.push(CornersPush(list.write(corners.size)(i => corners(i))))
          render.indices(indices.slice(first = 3, count = 8))
          render.drawIndexed(count = 6, instances = 2, first = 1, vertexOffset = 5, firstInstance = 2)
        })
        val seen = VulkanTestPixels.of(picture.whole)
        for ((x, y) <- seen.all) assert(seen.rgba(x, y).head == (if (x < 4 || (x >= 8 && x < 12)) 255 else 0), s"at $x, $y of $indexType")
      }
    }
  }

  deviceTest("a pass draws what compute has written into buffers and pictures, and samples what the pass before it has drawn") {
    withScope { scope =>
      val copy = scope(computeProgram(pushing[AddPush](VulkanGlslSuite.add)))
      val store = scope(computeProgram(pushing[StorePush](
        """if (i >= 256) return;
          |  ivec2 at = ivec2(i % 16, i / 16);
          |  imageStore(storages[push.to], at, texelFetch(textures[push.from], at, 0).brga);""".stripMargin,
        functions = "#extension GL_EXT_samplerless_texture_functions : require")))
      val source = scope(new VulkanBuffer[Int]("test/source", 6 * 8))
      val corners = scope(new VulkanBuffer[DrawCorner]("test/corners", 6))
      val upperLeft = quad(-1f, 0f, 0f, 1f, red).flatMap(corner => corner.productIterator.map(_.asInstanceOf[Float]))
      device.uploads.write(source.all)(i => java.lang.Float.floatToIntBits(upperLeft(i)))
      val plain = scope(cornersProgram[CornersPush]())
      val sampling = scope(cornersProgram[TexturePush](
        color = "result = texture(sampler2D(textures[push.picture], samplers[push.near]), gl_FragCoord.xy / 16.0);"))
      val sampler = device.samplers(VulkanSamplerInfo())
      val Seq(first, last) = Seq("first", "last").map(name => target(scope, s"test/$name"))
      val stored = scope(new VulkanImage(VulkanImageInfo("test/stored", VulkanFormat.Rgba8, 16, 16, storage = true)))
      val (intoFirst, intoLast) = (passInto("first", first.whole), passInto("last", last.whole))
      device.queue.run("test/chain") { list =>
        list.writes(corners).compute("corners") { compute =>
          compute.bind(copy)
          compute.push(AddPush(source.address, GpuOutput(corners.output.bits), source.count, added = 0))
          compute.dispatch(1, 1, 1)
        }
        list.reads(corners).render(intoFirst) { render =>
          render.bind(plain.pipeline(opaque, intoFirst))
          render.push(CornersPush(corners.address))
          render.draw(6)
        }
        list.writes(stored.whole).compute("store") { compute =>
          compute.bind(store)
          compute.push(StorePush(first.whole.texture, stored.whole.storage))
          compute.dispatch(groups(256), 1, 1)
        }
        list.render(intoLast) { render =>
          render.bind(sampling.pipeline(opaque, intoLast))
          val all = list.write(6)(i => everywhere(blue)(i))
          render.push(TexturePush(all, stored.whole.texture, sampler))
          render.draw(6)
        }
      }
      val seen = VulkanTestPixels.of(last.whole)
      // `brga` puts red into green
      for ((x, y) <- seen.all) assert(seen.rgba(x, y) == (if (x < 8 && y < 8) Seq(0, 255, 0, 255) else Seq(0, 0, 0, 255)), s"at $x, $y")
    }
  }
}

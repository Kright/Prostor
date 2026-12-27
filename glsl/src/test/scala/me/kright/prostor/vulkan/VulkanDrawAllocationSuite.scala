package me.kright.prostor.vulkan

import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.*

import scala.collection.immutable.ArraySeq

class VulkanDrawAllocationSuite extends VulkanDrawSuite, VulkanAllocationTests {
  deviceTest("a frame of a prepass, colour into two rectangles, two layers that sample it and a resolve of its own allocates nothing once warm") {
    withScope { scope =>
      val shade = "result = texture(sampler2D(textures[push.picture], samplers[push.near]), vec2(0.5));"
      val color = target(scope, "test/color", samples = 4)
      val depth = target(scope, "test/depth", VulkanFormat.D32Float, samples = 4)
      val mean = target(scope, "test/mean")
      val frame = DrawFrame(
        depthOnly = scope(cornersProgram[CornersPush](color = null)),
        plain = scope(cornersProgram[CornersPush]()),
        sampling = scope(cornersProgram[TexturePush](color = shade)),
        equal = VulkanPipelineState(depthCompare = VulkanCompare.Equal, depthWrite = false, blend = VulkanBlend.Premultiplied),
        prepass = new VulkanRenderPass("prepass", ArraySeq.empty, VulkanAttachment(depth.whole, far)),
        colors = new VulkanRenderPass("colours", ArraySeq(VulkanAttachment(color.whole, black)), VulkanAttachment(depth.whole, VulkanLoad.Keep)),
        resolve = new VulkanRenderPass("resolve", ArraySeq(VulkanAttachment(color.whole, VulkanLoad.Keep, store = false, VulkanResolve.Average(mean.whole)))),
        eyes = passInto("eyes", target(scope, "test/eyes", layers = 2).whole, VulkanLoad.Discard),
        indices = scope(new VulkanIndexBuffer("test/indices", VulkanIndexType.UInt16, 6)).all,
        corners = everywhere(green).toArray,
        mean = mean.whole,
        near = device.samplers(VulkanSamplerInfo()))
      device.uploads.write(frame.indices)(i => i)
      requireQuiet(drawFrame(frame, _))
      assert(VulkanTestPixels.of(mean.whole).rgba(8, 4) == bytes(green))
    }
  }

  cardTest("a frame that clears the draws, chooses them in a bracket and draws them allocates nothing once warm, by the count and without it") { card =>
    VulkanIndirectWays.each(card) {
      withScope { scope =>
        val quads = scope(new IndirectQuads(glsl))
        requireQuiet { i =>
          val ticket = device.queue.run("test/frame")(quads.frame(_, step = i % 5 + 1))
          ticket.await()
        }
      }
    }
  }

  private def drawFrame(frame: DrawFrame, i: Int)(using VulkanDevice): Unit = {
    import frame.*
    val ticket = device.queue.run("test/frame") { list =>
      val places = list.write(6)(k => corners(k))
      list.render(prepass) { render =>
        render.bind(depthOnly.pipeline(opaque, prepass))
        render.push(CornersPush(places))
        render.draw(6)
      }
      list.scope("colours") {
        var side = 0
        while (side < 2) {
          list.render(colors, x = side * 8, y = 0, width = 8, height = 16) { render =>
            render.within(x = side * 8, y = 8, width = 8, height = 8)
            render.clearDepth(0.25f)
            render.within(x = side * 8, y = 0, width = 8, height = 16)
            render.bind(plain.pipeline(equal, colors))
            render.push(CornersPush(places))
            render.indices(indices)
            render.drawIndexed(6, firstInstance = i % 3)
          }
          side += 1
        }
      }
      list.render(resolve)(_ => ())
      list.render(eyes) { render =>
        render.bind(sampling.pipeline(opaque, eyes))
        render.push(TexturePush(places, mean.texture, near))
        render.draw(6)
      }
    }
    ticket.await()
  }
}

private final case class DrawFrame(depthOnly: VulkanProgram, plain: VulkanProgram, sampling: VulkanProgram, equal: VulkanPipelineState,
                                   prepass: VulkanRenderPass, colors: VulkanRenderPass, resolve: VulkanRenderPass, eyes: VulkanRenderPass,
                                   indices: VulkanIndexSlice, corners: Array[DrawCorner], mean: VulkanImageView, near: GpuSampler)

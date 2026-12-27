package me.kright.prostor.tone

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.glsl.{CoveringProgram, GlslPiece}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.VulkanTestData.withScope
import me.kright.prostor.vulkan.struct.GpuStruct

import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq

/** The examples of `tone/README.md`; those of the colour of light and of mips are compiled only. */
class PictureReadmeSuite extends VulkanGlslSuite {
  deviceTest("a picture shown without a window, in a png file") {
    withScope { scope =>
      val frames = scope(new VulkanFrames())
      Files.deleteIfExists(Path.of("target/pictures/frame.png"))

      val picture = scope(new HdrPicture("main", width = 1280, height = 800))
      val shown = scope(new VulkanImage(VulkanImageInfo("shown", VulkanFormat.Rgba8, 1280, 800, target = true)))
      val viewpoint = Viewpoint(Camera(Pga3dMotor.id, fovY = 1.0, aspect = 1.6), picture)
      val glare = scope(new Glare(glsl))
      val meter = scope(new Meter(glsl, glare))
      val eye = new EyeAdaptation
      val tone = scope(new EyeTone(glsl, glare))

      for (_ <- 0 until 4) {
        frames.await()
        picture.exposure = eye.follow(meter.poll(), seconds = 1.0 / 120)
        frames.frame { list =>
          list.render(picture.cleared)(render => ())
          picture.resolve(list)
          tone.prepare(list, viewpoint, picture)
          meter.measure(list, viewpoint, picture)
          tone.draw(list, picture, shown)
        }
      }
      VulkanPng.save(shown.whole, Path.of("target/pictures/frame.png"))

      assert(VulkanTestPixels.of(shown.whole).rgba(640, 400) == Seq(0, 0, 0, 255))
      assert(Files.size(Path.of("target/pictures/frame.png")) > 0)
    }
  }

  private val stripeText = "layout(location = 0) out vec4 color;\nvoid main() { color = vec4(gl_FragCoord.x > 40.0 && gl_FragCoord.x < 60.0 ? 0.5 / 64.0 : 0.0); }"
  private val rippleText =
    """layout(push_constant) uniform Push { RipplePush push; };
      |layout(location = 0) out vec4 color;
      |void main() {
      |  vec2 at = gl_FragCoord.xy + vec2(8.0 * sin(0.1 * gl_FragCoord.y), 0.0);
      |  vec2 size = textureSize(sampler2D(textures[push.behind], samplers[push.linear]), 0);
      |  vec3 stored = textureLod(sampler2D(textures[push.behind], samplers[push.linear]), at / size, 0.0).rgb;
      |  color = vec4(inFormat(stored), 1.0);
      |}""".stripMargin

  for (samples <- ArraySeq(1, 4)) {
    deviceTest(s"a pass of one's own that reads what is drawn by then and draws over it, samples: $samples") {
      withScope { scope =>
        val picture = scope(new HdrPicture("main", 100, 80, samples = samples))
        val behind = scope(new VulkanImage(VulkanImageInfo("behind", picture.colorFormat, picture.width, picture.height)))
        val viewpoint = Viewpoint(Camera(Pga3dMotor.id, fovY = 1.0, aspect = 1.25), picture)
        val linear = device.samplers(VulkanSamplerInfo(VulkanFilter.Linear, VulkanWrap.ClampToEdge, VulkanWrap.ClampToEdge))
        val tone = scope(new PlainTone(glsl))
        val shown = PaintedPictures.shownOf(scope, picture)
        val overAll = VulkanPipelineState(depthCompare = VulkanCompare.Always, depthWrite = false)
        val stripe = scope(new CoveringProgram("stripe", new GlslPiece("stripe.frag", ArraySeq.empty, stripeText), glsl, overAll))
        val fragment = new GlslPiece("ripple.frag", ArraySeq(GpuStruct[RipplePush]), rippleText, ViewGlsl.table, ViewGlsl.light)
        val ripple = scope(new CoveringProgram("ripple", fragment, glsl, overAll))

        device.queue.run("test/ripple") { list =>
          list.render(picture.cleared) { render =>
            render.bind(stripe.raw.pipeline(overAll, picture.cleared))
            render.draw(vertices = 3)
          }
          picture.resolve(list)
          list.blit(picture.resolved.whole, behind.whole)
          list.render(picture.kept) { render =>
            ripple.draw(render)(RipplePush(behind.whole.texture, linear))
          }
          picture.resolve(list)
          tone.prepare(list, viewpoint, picture)
          tone.draw(list, picture, shown)
        }
        val seen = VulkanTestPixels.of(shown.whole)
        for ((x, y) <- seen.all; from = x + 0.5 + 8 * Math.sin(0.1 * (y + 0.5)) if Math.abs(from - 40) > 1 && Math.abs(from - 60) > 1) {
          assert((seen.rgba(x, y)(0) > 100) == (from > 40 && from < 60), s"$x, $y")
        }
      }
    }
  }

  private def getUsedToColor(eye: EyeAdaptation, meter: Meter, tone: EyeTone, seconds: Double): Unit = {
    eye.colorShare = 0.5
    meter.readsColor = eye.colorShare > 0
    tone.white = eye.followColor(meter.color, seconds)
  }

  private def fillMips(scope: CloseableScope, list: VulkanCommandList)(using VulkanDevice): Unit = {
    val screen = scope(new HdrPicture("screen", 640, 360, mips = true))
    val mips = scope(new PictureMips(glsl))

    screen.resolve(list)
    mips.fill(list, screen.resolved)
  }
}
